package mx.edu.itch.usuarios.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import mx.edu.itch.usuarios.client.AndroidSmsClient;
import mx.edu.itch.usuarios.client.SmsClient;
import mx.edu.itch.usuarios.config.Limitador;
import mx.edu.itch.usuarios.config.UsuarioAutenticado;
import mx.edu.itch.usuarios.dto.UsuarioResponseDTO;
import mx.edu.itch.usuarios.entity.Usuario;
import mx.edu.itch.usuarios.exception.DemasiadasPeticionesException;
import mx.edu.itch.usuarios.exception.RecursoNoEncontradoException;
import mx.edu.itch.usuarios.exception.ServicioNoDisponibleException;
import mx.edu.itch.usuarios.exception.SinPermisoException;
import mx.edu.itch.usuarios.exception.ValidacionException;
import mx.edu.itch.usuarios.mapper.UsuarioMapper;
import mx.edu.itch.usuarios.repository.UsuarioRepository;

/**
 * Verificacion del telefono por SMS (demo, contrato seccion 7). Solo marca telefonoVerificado: no bloquea nada y no
 * es segundo paso. Solo el dueno del perfil. Limite: 1 codigo cada 60 s y 5 por dia por cuenta.
 *
 * Dos proveedores (SMS_PROVEEDOR):
 * - android (por defecto): un celular con la app SMS Gateway for Android manda el SMS desde su chip. Llega a cualquier
 *   numero. El codigo lo genera este servicio y se guarda con BCrypt (vence en 10 min, 5 intentos), igual que el del
 *   correo.
 * - twilio: Twilio Verify genera, manda y revisa el codigo (con la cuenta de prueba solo llega a numeros verificados).
 */
@Service
public class TelefonoService {

    public static final String ANDROID = "android";
    public static final String TWILIO = "twilio";

    private static final ZoneId MEXICO = ZoneId.of("America/Mexico_City");
    private static final int ESPERA_SEGUNDOS = 60;
    private static final int MAXIMO_POR_DIA = 5;
    private static final int MINUTOS = 10;
    private static final int INTENTOS = 5;

    private final UsuarioRepository usuarioRepository;
    private final UsuarioMapper usuarioMapper;
    private final SmsClient twilio;
    private final AndroidSmsClient android;
    private final Limitador limitador;
    private final boolean activo;
    private final String proveedor;
    private final Clock reloj;
    private final PasswordEncoder bcrypt = new BCryptPasswordEncoder();
    private final SecureRandom azar = new SecureRandom();

    @Autowired
    public TelefonoService(UsuarioRepository usuarioRepository, UsuarioMapper usuarioMapper, SmsClient twilio,
            AndroidSmsClient android, Limitador limitador, @Value("${sms.activo:false}") boolean activo,
            @Value("${sms.proveedor:android}") String proveedor) {
        this(usuarioRepository, usuarioMapper, twilio, android, limitador, activo, proveedor, Clock.system(MEXICO));
    }

    TelefonoService(UsuarioRepository usuarioRepository, UsuarioMapper usuarioMapper, SmsClient twilio,
            AndroidSmsClient android, Limitador limitador, boolean activo, String proveedor, Clock reloj) {
        this.usuarioRepository = usuarioRepository;
        this.usuarioMapper = usuarioMapper;
        this.twilio = twilio;
        this.android = android;
        this.limitador = limitador;
        this.activo = activo;
        this.proveedor = TWILIO.equalsIgnoreCase(proveedor.trim()) ? TWILIO : ANDROID;
        this.reloj = reloj;
    }

    /** POST /{id}/telefono/codigo: manda un SMS con el codigo al telefono del perfil. */
    @Transactional
    public void enviarCodigo(Long id, UsuarioAutenticado solicitante) {
        Usuario usuario = delDueno(id, solicitante);
        revisarActivo();
        String telefono = formatoTwilio(usuario.getTelefono());

        long espera = limitador.intentar("sms|" + id, 1, ESPERA_SEGUNDOS);
        if (espera > 0) {
            throw new DemasiadasPeticionesException("Espera " + espera + " s para pedir otro codigo", espera);
        }
        long manana = limitador.intentar("sms-dia|" + id, MAXIMO_POR_DIA, 24 * 3600L);
        if (manana > 0) {
            throw new DemasiadasPeticionesException(
                    "Ya pediste " + MAXIMO_POR_DIA + " codigos hoy, intenta manana", manana);
        }

        if (TWILIO.equals(proveedor)) {
            twilio.enviarCodigo(telefono);
            return;
        }
        // Android: el codigo es nuestro. Pedir otro invalida el anterior
        String codigo = String.format("%06d", azar.nextInt(1_000_000));
        usuario.setTelefonoCodigoHash(bcrypt.encode(codigo));
        usuario.setTelefonoCodigoExpira(LocalDateTime.now(reloj).plusMinutes(MINUTOS));
        usuario.setTelefonoCodigoIntentos(0);
        usuarioRepository.save(usuario);
        // Sin acentos para que quepa en un solo SMS
        android.enviar(telefono, "Tu codigo de EventoITCH es " + codigo + ". Vence en " + MINUTOS
                + " min. No lo compartas con nadie.");
    }

    /**
     * POST /{id}/telefono/verificar: si el codigo coincide, el telefono queda verificado.
     * Un codigo equivocado se cuenta aunque responda 400 (noRollbackFor).
     */
    @Transactional(noRollbackFor = ValidacionException.class)
    public UsuarioResponseDTO verificar(Long id, String codigo, UsuarioAutenticado solicitante) {
        Usuario usuario = delDueno(id, solicitante);
        revisarActivo();
        String telefono = formatoTwilio(usuario.getTelefono());

        if (TWILIO.equals(proveedor)) {
            if (!twilio.verificarCodigo(telefono, codigo)) {
                throw new ValidacionException("El codigo no coincide o ya vencio, pide otro");
            }
        } else {
            revisarCodigoPropio(usuario, codigo);
        }
        usuario.setTelefonoVerificado(true);
        usuario.setTelefonoCodigoHash(null);
        usuario.setTelefonoCodigoExpira(null);
        usuario.setTelefonoCodigoIntentos(0);
        return usuarioMapper.toResponse(usuarioRepository.save(usuario));
    }

    private void revisarCodigoPropio(Usuario usuario, String codigo) {
        if (usuario.getTelefonoCodigoHash() == null) {
            throw new ValidacionException("Primero pide un codigo");
        }
        if (usuario.getTelefonoCodigoExpira().isBefore(LocalDateTime.now(reloj))) {
            throw new ValidacionException("El codigo ya vencio, pide otro");
        }
        if (usuario.getTelefonoCodigoIntentos() >= INTENTOS) {
            throw new ValidacionException("Ya usaste los " + INTENTOS + " intentos, pide otro codigo");
        }
        if (!bcrypt.matches(codigo, usuario.getTelefonoCodigoHash())) {
            int usados = usuario.getTelefonoCodigoIntentos() + 1;
            usuario.setTelefonoCodigoIntentos(usados);
            usuarioRepository.save(usuario);
            int quedan = INTENTOS - usados;
            throw new ValidacionException(quedan > 0
                    ? "Codigo incorrecto, te quedan " + quedan + " intentos"
                    : "Codigo incorrecto; ya no quedan intentos, pide otro codigo");
        }
    }

    /** 503 "La verificacion por SMS no esta activa" si SMS_ACTIVO=false o faltan las llaves del proveedor. */
    private void revisarActivo() {
        if (!activo) {
            throw new ServicioNoDisponibleException(SmsClient.APAGADO);
        }
        if (TWILIO.equals(proveedor)) {
            twilio.revisarActivo();
        } else if (!android.isConfigurado()) {
            throw new ServicioNoDisponibleException(SmsClient.APAGADO
                    + ": faltan ANDROID_SMS_USUARIO y ANDROID_SMS_PASSWORD");
        }
    }

    private Usuario delDueno(Long id, UsuarioAutenticado solicitante) {
        if (!id.equals(solicitante.usuarioId())) {
            throw new SinPermisoException("Solo puedes verificar tu propio telefono");
        }
        return usuarioRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("No existe un usuario con id " + id));
    }

    /** "747 123 4567" -> "+527471234567". Acepta 10 digitos, o 12 empezando con 52. */
    static String formatoTwilio(String telefono) {
        String digitos = telefono == null ? "" : telefono.replaceAll("\\D", "");
        if (digitos.length() == 10) {
            return "+52" + digitos;
        }
        if (digitos.length() == 12 && digitos.startsWith("52")) {
            return "+" + digitos;
        }
        if (digitos.isEmpty()) {
            throw new ValidacionException("Primero agrega tu telefono en Mi informacion");
        }
        throw new ValidacionException("El telefono debe tener 10 digitos para mandarle un SMS");
    }
}
