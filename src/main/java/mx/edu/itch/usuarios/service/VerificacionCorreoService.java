package mx.edu.itch.usuarios.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import mx.edu.itch.usuarios.client.CodigoCorreoEvent;
import mx.edu.itch.usuarios.config.Limitador;
import mx.edu.itch.usuarios.config.UsuarioAutenticado;
import mx.edu.itch.usuarios.dto.UsuarioResponseDTO;
import mx.edu.itch.usuarios.entity.EstadoUsuario;
import mx.edu.itch.usuarios.entity.Usuario;
import mx.edu.itch.usuarios.exception.ConflictoException;
import mx.edu.itch.usuarios.exception.DemasiadasPeticionesException;
import mx.edu.itch.usuarios.exception.RecursoNoEncontradoException;
import mx.edu.itch.usuarios.exception.SinPermisoException;
import mx.edu.itch.usuarios.exception.ValidacionException;
import mx.edu.itch.usuarios.mapper.UsuarioMapper;
import mx.edu.itch.usuarios.repository.UsuarioRepository;

/**
 * Verificacion del correo con un codigo de 6 digitos (contrato, seccion 7, "Verificacion del correo").
 *
 * - El codigo es al azar (SecureRandom) y se guarda con BCrypt: si alguien ve la base, no ve los codigos.
 * - Vence en VERIFICACION_EMAIL_MINUTOS (15), sirve una vez y aguanta 5 intentos; despues hay que pedir otro.
 * - Pedir otro invalida el anterior. Maximo 1 cada 60 s y 5 por hora por cuenta.
 * - Mientras no lo confirme, ms-autenticacion no la deja iniciar sesion (403 EMAIL_NO_VERIFICADO).
 */
@Service
public class VerificacionCorreoService {

    static final int INTENTOS = 5;
    static final long ESPERA_SEGUNDOS = 60;
    static final int CODIGOS_POR_HORA = 5;

    static final String CODIGO_INVALIDO = "El codigo no es valido o ya vencio; pide uno nuevo";

    private static final Logger log = LoggerFactory.getLogger(VerificacionCorreoService.class);
    private static final ZoneId MEXICO = ZoneId.of("America/Mexico_City");

    private final UsuarioRepository usuarioRepository;
    private final UsuarioMapper usuarioMapper;
    private final ApplicationEventPublisher eventos;
    private final Limitador limitador;
    private final int minutos;
    private final Clock reloj;
    private final PasswordEncoder bcrypt = new BCryptPasswordEncoder();
    private final SecureRandom azar = new SecureRandom();

    @Autowired
    public VerificacionCorreoService(UsuarioRepository usuarioRepository, UsuarioMapper usuarioMapper,
            ApplicationEventPublisher eventos, Limitador limitador,
            @Value("${verificacion.email-minutos:15}") int minutos) {
        this(usuarioRepository, usuarioMapper, eventos, limitador, minutos, Clock.system(MEXICO));
    }

    VerificacionCorreoService(UsuarioRepository usuarioRepository, UsuarioMapper usuarioMapper,
            ApplicationEventPublisher eventos, Limitador limitador, int minutos, Clock reloj) {
        this.usuarioRepository = usuarioRepository;
        this.usuarioMapper = usuarioMapper;
        this.eventos = eventos;
        this.limitador = limitador;
        this.minutos = minutos;
        this.reloj = reloj;
    }

    /**
     * Deja la cuenta sin verificar con un codigo nuevo (todavia no la guarda ni manda el correo).
     * @return el codigo, para mandarlo con {@link #enviar} cuando la cuenta ya tenga id
     */
    String prepararCodigo(Usuario usuario) {
        String codigo = String.format("%06d", azar.nextInt(1_000_000));
        LocalDateTime ahora = LocalDateTime.now(reloj);
        usuario.setEmailVerificado(false);
        usuario.setVerificacionHash(bcrypt.encode(codigo));
        usuario.setVerificacionExpira(ahora.plusMinutes(minutos));
        usuario.setVerificacionIntentos(0);
        usuario.setVerificacionEnviada(ahora);
        return codigo;
    }

    /** Pide el correo con el codigo; se manda cuando la transaccion ya se guardo (ver NotificacionClient). */
    void enviar(Usuario usuario, String codigo, boolean bienvenida) {
        eventos.publishEvent(new CodigoCorreoEvent(usuario.getId(), usuario.getNombre(), usuario.getEmail(), codigo,
                minutos, bienvenida));
    }

    /**
     * POST /verificar-correo (publico). Un codigo equivocado se cuenta aunque responda 400 (noRollbackFor).
     * Si la cuenta no existe se responde lo mismo que con un codigo vencido, para no revelar que cuentas existen.
     */
    @Transactional(noRollbackFor = ValidacionException.class)
    public void verificar(String usuarioLogin, String codigo) {
        Usuario usuario = buscarPorLogin(usuarioLogin).orElseThrow(() -> new ValidacionException(CODIGO_INVALIDO));
        if (usuario.isEmailVerificado()) {
            return; // ya estaba: no es error (por ejemplo, si le dio dos veces al boton)
        }
        boolean vigente = usuario.getVerificacionHash() != null && usuario.getVerificacionExpira() != null
                && usuario.getVerificacionExpira().isAfter(LocalDateTime.now(reloj))
                && usuario.getVerificacionIntentos() < INTENTOS;
        if (!vigente) {
            throw new ValidacionException(CODIGO_INVALIDO);
        }
        if (!bcrypt.matches(codigo, usuario.getVerificacionHash())) {
            int intentos = usuario.getVerificacionIntentos() + 1;
            usuario.setVerificacionIntentos(intentos);
            usuarioRepository.save(usuario);
            int quedan = INTENTOS - intentos;
            throw new ValidacionException(quedan > 0
                    ? "Codigo incorrecto, te " + (quedan == 1 ? "queda 1 intento" : "quedan " + quedan + " intentos")
                    : "Codigo incorrecto; ya no quedan intentos, pide un codigo nuevo");
        }
        marcarVerificado(usuario);
        usuarioRepository.save(usuario);
        log.info("Correo verificado del usuario {}", usuario.getId());
    }

    /**
     * POST /verificar-correo/reenviar (publico). Siempre termina bien (204) aunque la cuenta no exista, ya este
     * verificada o haya pedido otro hace poco: asi nadie puede averiguar que cuentas existen.
     */
    @Transactional
    public void reenviarPublico(String usuarioLogin) {
        Optional<Usuario> encontrado = buscarPorLogin(usuarioLogin);
        if (encontrado.isEmpty() || encontrado.get().isEmailVerificado()
                || encontrado.get().getEstado() != EstadoUsuario.ACTIVO) {
            return;
        }
        try {
            reenviar(encontrado.get());
        } catch (DemasiadasPeticionesException e) {
            log.info("Codigo no reenviado al usuario {}: {}", encontrado.get().getId(), e.getMessage());
        }
    }

    /** POST /{id}/verificar-correo/reenviar: el dueno del perfil o un ADMINISTRADOR. Aqui si se dice por que no. */
    @Transactional
    public void reenviar(Long id, UsuarioAutenticado solicitante) {
        if (!id.equals(solicitante.usuarioId()) && !solicitante.actuaComoAdministrador()) {
            throw new SinPermisoException("Solo puedes pedir el codigo de tu propia cuenta");
        }
        Usuario usuario = obtener(id);
        if (usuario.isEmailVerificado()) {
            throw new ConflictoException("El correo de esta cuenta ya esta verificado");
        }
        reenviar(usuario);
    }

    /** PATCH /{id}/verificar-correo: ADMINISTRADOR (a mano) o ms-autenticacion (al cambiar la temporal). */
    @Transactional
    public UsuarioResponseDTO marcarVerificado(Long id) {
        Usuario usuario = obtener(id);
        if (!usuario.isEmailVerificado()) {
            marcarVerificado(usuario);
            usuario = usuarioRepository.save(usuario);
        }
        return usuarioMapper.toResponse(usuario);
    }

    private void reenviar(Usuario usuario) {
        LocalDateTime ahora = LocalDateTime.now(reloj);
        if (usuario.getVerificacionEnviada() != null) {
            long pasaron = Duration.between(usuario.getVerificacionEnviada(), ahora).getSeconds();
            if (pasaron < ESPERA_SEGUNDOS) {
                long faltan = ESPERA_SEGUNDOS - pasaron;
                throw new DemasiadasPeticionesException("Espera " + faltan + " segundos para pedir otro codigo", faltan);
            }
        }
        long espera = limitador.intentar("codigo-correo|" + usuario.getId(), CODIGOS_POR_HORA, 3600);
        if (espera > 0) {
            throw new DemasiadasPeticionesException("Ya pediste " + CODIGOS_POR_HORA
                    + " codigos en la ultima hora; espera " + (espera + 59) / 60 + " minutos", espera);
        }
        String codigo = prepararCodigo(usuario);
        usuarioRepository.save(usuario);
        enviar(usuario, codigo, false);
    }

    private static void marcarVerificado(Usuario usuario) {
        usuario.setEmailVerificado(true);
        usuario.setVerificacionHash(null);
        usuario.setVerificacionExpira(null);
        usuario.setVerificacionIntentos(0);
    }

    /** El usuario con el que inicia sesion: numero de control (estudiantes), RFC (personal) o email (invitados). */
    private Optional<Usuario> buscarPorLogin(String login) {
        String texto = login.trim();
        if (texto.contains("@")) {
            return usuarioRepository.findByEmail(texto.toLowerCase());
        }
        return usuarioRepository.findByNumeroControl(texto)
                .or(() -> usuarioRepository.findByRfc(texto.toUpperCase()));
    }

    private Usuario obtener(Long id) {
        return usuarioRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("No existe un usuario con id " + id));
    }
}
