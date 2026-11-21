package mx.edu.itch.usuarios.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import mx.edu.itch.usuarios.client.SmsClient;
import mx.edu.itch.usuarios.config.Limitador;
import mx.edu.itch.usuarios.config.UsuarioAutenticado;
import mx.edu.itch.usuarios.dto.UsuarioResponseDTO;
import mx.edu.itch.usuarios.entity.Usuario;
import mx.edu.itch.usuarios.exception.DemasiadasPeticionesException;
import mx.edu.itch.usuarios.exception.RecursoNoEncontradoException;
import mx.edu.itch.usuarios.exception.SinPermisoException;
import mx.edu.itch.usuarios.exception.ValidacionException;
import mx.edu.itch.usuarios.mapper.UsuarioMapper;
import mx.edu.itch.usuarios.repository.UsuarioRepository;

/**
 * Verificacion del telefono por SMS (demo con Twilio Verify, contrato seccion 7). Solo marca telefonoVerificado:
 * no bloquea nada y no es segundo paso. Solo el dueno del perfil. Limite: 1 codigo cada 60 s y 5 por dia por cuenta.
 */
@Service
@RequiredArgsConstructor
public class TelefonoService {

    private static final int ESPERA_SEGUNDOS = 60;
    private static final int MAXIMO_POR_DIA = 5;

    private final UsuarioRepository usuarioRepository;
    private final UsuarioMapper usuarioMapper;
    private final SmsClient smsClient;
    private final Limitador limitador;

    /** POST /{id}/telefono/codigo: Twilio manda un SMS con el codigo al telefono del perfil. */
    public void enviarCodigo(Long id, UsuarioAutenticado solicitante) {
        Usuario usuario = delDueno(id, solicitante);
        smsClient.revisarActivo();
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
        smsClient.enviarCodigo(telefono);
    }

    /** POST /{id}/telefono/verificar: si Twilio dice que el codigo coincide, el telefono queda verificado. */
    @Transactional
    public UsuarioResponseDTO verificar(Long id, String codigo, UsuarioAutenticado solicitante) {
        Usuario usuario = delDueno(id, solicitante);
        smsClient.revisarActivo();
        String telefono = formatoTwilio(usuario.getTelefono());
        if (!smsClient.verificarCodigo(telefono, codigo)) {
            throw new ValidacionException("El codigo no coincide o ya vencio, pide otro");
        }
        usuario.setTelefonoVerificado(true);
        return usuarioMapper.toResponse(usuarioRepository.save(usuario));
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
