package mx.edu.itch.usuarios.service;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import mx.edu.itch.usuarios.client.AlertaUsuarioEvent;
import mx.edu.itch.usuarios.client.NotificacionClient;
import mx.edu.itch.usuarios.client.UsuarioCreadoEvent;
import mx.edu.itch.usuarios.config.UsuarioAutenticado;
import mx.edu.itch.usuarios.dto.UsuarioRequestDTO;
import mx.edu.itch.usuarios.dto.UsuarioResponseDTO;
import mx.edu.itch.usuarios.entity.EstadoUsuario;
import mx.edu.itch.usuarios.entity.TipoUsuario;
import mx.edu.itch.usuarios.entity.Usuario;
import mx.edu.itch.usuarios.exception.ConflictoException;
import mx.edu.itch.usuarios.exception.RecursoNoEncontradoException;
import mx.edu.itch.usuarios.exception.SinPermisoException;
import mx.edu.itch.usuarios.exception.ValidacionException;
import mx.edu.itch.usuarios.mapper.UsuarioMapper;
import mx.edu.itch.usuarios.repository.UsuarioRepository;

/**
 * Reglas de negocio de los usuarios (contrato, seccion 7).
 * El controller nunca habla con el repository: siempre pasa por aqui.
 */
@Service
@RequiredArgsConstructor
public class UsuarioService {

    private final UsuarioRepository usuarioRepository;
    private final UsuarioMapper usuarioMapper;
    private final ApplicationEventPublisher eventos;
    private final NotificacionClient notificacionClient;

    private static final Logger log = LoggerFactory.getLogger(UsuarioService.class);

    static final String AVISO_SIN_CORREO =
            "El correo de bienvenida no fue enviado: el servicio de notificaciones no esta conectado";

    static final String AVISO_CORREO_PEDIDO = "Se pidio el correo de bienvenida para ";

    /**
     * Crea un usuario. Si la persona ya existia pero estaba INACTIVA (mismo email, numero de control o RFC),
     * no se crea otra fila: se reactiva la que ya tenia con los datos nuevos (nota del proyecto integrador).
     */
    @Transactional
    public UsuarioResponseDTO crear(UsuarioRequestDTO dto) {
        Usuario nuevo = usuarioMapper.toEntity(dto);
        validarDocumentoSegunTipo(nuevo);

        Optional<Usuario> inactivo = buscarInactivo(nuevo);
        if (inactivo.isPresent()) {
            Usuario usuario = inactivo.get();
            usuarioMapper.copiarDatos(dto, usuario);
            validarDuplicados(usuario, usuario.getId());
            usuario.setEstado(EstadoUsuario.ACTIVO);
            return avisarCreacion(usuarioRepository.save(usuario));
        }

        validarDuplicados(nuevo, null);
        nuevo.setEstado(EstadoUsuario.ACTIVO);
        return avisarCreacion(usuarioRepository.save(nuevo));
    }

    /**
     * Correo de bienvenida: solo se pide si ms-notificaciones esta conectado a Eureka.
     * El envio de verdad ocurre DESPUES de responder (al terminar la transaccion y en otro hilo, ver
     * NotificacionClient), asi que aqui no sabemos si llego: el aviso dice "se pidio", no "se envio".
     * Si al final falla, queda en el log de ms-usuarios ("Correo de bienvenida NO enviado").
     */
    private UsuarioResponseDTO avisarCreacion(Usuario guardado) {
        UsuarioResponseDTO respuesta = usuarioMapper.toResponse(guardado);
        if (notificacionClient.disponible()) {
            eventos.publishEvent(new UsuarioCreadoEvent(guardado.getId(), guardado.getNombre()));
            respuesta.setAvisoCorreo(AVISO_CORREO_PEDIDO + guardado.getEmail() + "; puede tardar unos minutos en llegar");
        } else {
            log.warn("Correo de bienvenida NO enviado (usuario {}): ms-notificaciones no esta conectado a Eureka",
                    guardado.getId());
            respuesta.setAvisoCorreo(AVISO_SIN_CORREO);
        }
        return respuesta;
    }

    @Transactional(readOnly = true)
    public List<UsuarioResponseDTO> listar(TipoUsuario tipo, EstadoUsuario estado) {
        List<Usuario> usuarios;
        if (tipo != null && estado != null) {
            usuarios = usuarioRepository.findByTipoUsuarioAndEstado(tipo, estado);
        } else if (tipo != null) {
            usuarios = usuarioRepository.findByTipoUsuario(tipo);
        } else if (estado != null) {
            usuarios = usuarioRepository.findByEstado(estado);
        } else {
            usuarios = usuarioRepository.findAll();
        }
        return usuarios.stream().map(usuarioMapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public UsuarioResponseDTO buscarPorId(Long id) {
        return usuarioMapper.toResponse(obtener(id));
    }

    /** Para otros microservicios: los ids que no existen simplemente no vienen en la lista. */
    @Transactional(readOnly = true)
    public List<UsuarioResponseDTO> buscarLote(List<Long> ids) {
        return usuarioRepository.findAllById(ids).stream().map(usuarioMapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public UsuarioResponseDTO buscarPorNumeroControl(String numeroControl) {
        return usuarioRepository.findByNumeroControl(numeroControl.trim())
                .map(usuarioMapper::toResponse)
                .orElseThrow(() -> new RecursoNoEncontradoException(
                        "No existe un usuario con numero de control " + numeroControl));
    }

    /** Solo el dueno del perfil o un ADMINISTRADOR. Solo el ADMINISTRADOR puede cambiar el tipoUsuario. */
    @Transactional
    public UsuarioResponseDTO actualizar(Long id, UsuarioRequestDTO dto, UsuarioAutenticado solicitante) {
        boolean esAdmin = solicitante.esAdministrador();
        if (!esAdmin && !id.equals(solicitante.usuarioId())) {
            throw new SinPermisoException("Solo puedes modificar tu propio perfil");
        }

        Usuario usuario = obtener(id);
        if (!esAdmin && dto.getTipoUsuario() != usuario.getTipoUsuario()) {
            throw new SinPermisoException("Solo un administrador puede cambiar el tipo de usuario");
        }
        if (dto.getTipoUsuario() != TipoUsuario.ADMINISTRADOR) {
            protegerUltimoAdministrador(usuario, "quitarle el rol");
        }

        TipoUsuario tipoAnterior = usuario.getTipoUsuario();
        usuarioMapper.copiarDatos(dto, usuario);
        validarDocumentoSegunTipo(usuario);
        validarDuplicados(usuario, id);
        Usuario guardado = usuarioRepository.save(usuario);

        if (tipoAnterior != guardado.getTipoUsuario()) {
            // Alerta 3: al usuario afectado
            alertar(guardado.getId(), "Alerta de seguridad: tu tipo de usuario cambio",
                    "Hola " + guardado.getNombre() + ",\n\nUn administrador cambio tu tipo de usuario en EventoITCH de "
                            + tipoAnterior + " a " + guardado.getTipoUsuario() + ".\n"
                            + "El cambio se aplica la proxima vez que inicies sesion." + FIRMA);
            if (guardado.getTipoUsuario() == TipoUsuario.ADMINISTRADOR) {
                avisarNuevoAdministrador(guardado, solicitante.usuarioId()); // alerta 6
            }
        }
        return usuarioMapper.toResponse(guardado);
    }

    @Transactional
    public UsuarioResponseDTO cambiarEstado(Long id, EstadoUsuario estado) {
        return cambiarEstado(id, estado, true);
    }

    /** avisar=false cuando lo pide ms-autenticacion para compensar un registro que fallo (no es un cambio real). */
    private UsuarioResponseDTO cambiarEstado(Long id, EstadoUsuario estado, boolean avisar) {
        Usuario usuario = obtener(id);
        if (estado == EstadoUsuario.INACTIVO) {
            protegerUltimoAdministrador(usuario, "desactivar");
        }
        EstadoUsuario anterior = usuario.getEstado();
        usuario.setEstado(estado);
        Usuario guardado = usuarioRepository.save(usuario);
        if (avisar && anterior != estado) {
            // Alerta 3: al usuario afectado
            String texto = estado == EstadoUsuario.INACTIVO
                    ? "Un administrador desactivo tu cuenta de EventoITCH. Ya no podras iniciar sesion."
                    : "Un administrador volvio a activar tu cuenta de EventoITCH. Ya puedes iniciar sesion.";
            alertar(guardado.getId(), "Alerta de seguridad: tu cuenta fue "
                    + (estado == EstadoUsuario.INACTIVO ? "desactivada" : "activada"),
                    "Hola " + guardado.getNombre() + ",\n\n" + texto + FIRMA);
        }
        return usuarioMapper.toResponse(guardado);
    }

    /** Alerta 6: a los demas ADMINISTRADOR activos. */
    private void avisarNuevoAdministrador(Usuario nuevo, Long cambiadoPor) {
        String mensaje = "Ahora " + nuevo.getNombre() + " " + nuevo.getApellidos() + " (usuario " + nuevo.getId()
                + ") es ADMINISTRADOR de EventoITCH.\n"
                + (cambiadoPor != null ? "El cambio lo hizo el usuario " + cambiadoPor + ".\n" : "")
                + "\nSi nadie del equipo lo autorizo, revisalo en la seccion Usuarios.\n\nEquipo EventoITCH";
        usuarioRepository.findByTipoUsuarioAndEstado(TipoUsuario.ADMINISTRADOR, EstadoUsuario.ACTIVO).stream()
                .filter(admin -> !admin.getId().equals(nuevo.getId()))
                .forEach(admin -> alertar(admin.getId(), "Alerta de seguridad: nuevo administrador", mensaje));
    }

    private void alertar(Long usuarioId, String titulo, String mensaje) {
        eventos.publishEvent(new AlertaUsuarioEvent(usuarioId, titulo, mensaje));
    }

    private static final String FIRMA =
            "\n\nSi no reconoces este cambio, contacta al administrador.\n\nEquipo EventoITCH";

    /**
     * Como el root de MySQL: siempre debe quedar al menos un ADMINISTRADOR activo.
     * Si el usuario es el ultimo, no se deja desactivar ni quitarle el rol (409).
     */
    private void protegerUltimoAdministrador(Usuario usuario, String accion) {
        boolean esAdminActivo = usuario.getTipoUsuario() == TipoUsuario.ADMINISTRADOR
                && usuario.getEstado() == EstadoUsuario.ACTIVO;
        if (esAdminActivo
                && usuarioRepository.countByTipoUsuarioAndEstado(TipoUsuario.ADMINISTRADOR, EstadoUsuario.ACTIVO) <= 1) {
            throw new ConflictoException("No se puede " + accion
                    + " al ultimo ADMINISTRADOR activo; primero crea o activa otro administrador");
        }
    }

    /**
     * DELETE (ADMINISTRADOR o llave interna): borrado logico, la fila se queda y pasa a INACTIVO (0).
     * Si la persona se vuelve a registrar, crear() la reactiva.
     */
    @Transactional
    public void desactivar(Long id, UsuarioAutenticado solicitante) {
        // Si lo pide ms-autenticacion con la llave interna es la compensacion de un registro fallido: no se avisa
        boolean avisar = solicitante == null || !solicitante.esInterno();
        cambiarEstado(id, EstadoUsuario.INACTIVO, avisar);
    }

    private Usuario obtener(Long id) {
        return usuarioRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("No existe un usuario con id " + id));
    }

    /** Busca un usuario INACTIVO con el mismo email, numero de control o RFC. */
    private Optional<Usuario> buscarInactivo(Usuario usuario) {
        return Stream.of(
                usuarioRepository.findByEmail(usuario.getEmail()),
                usuario.getNumeroControl() == null ? Optional.<Usuario>empty()
                        : usuarioRepository.findByNumeroControl(usuario.getNumeroControl()),
                usuario.getRfc() == null ? Optional.<Usuario>empty()
                        : usuarioRepository.findByRfc(usuario.getRfc()))
                .flatMap(Optional::stream)
                .filter(u -> u.getEstado() == EstadoUsuario.INACTIVO)
                .findFirst();
    }

    /** ESTUDIANTE exige numeroControl; DOCENTE, ADMINISTRADOR y ORGANIZADOR exigen RFC; INVITADO ninguno. */
    private void validarDocumentoSegunTipo(Usuario usuario) {
        switch (usuario.getTipoUsuario()) {
            case ESTUDIANTE -> {
                if (usuario.getNumeroControl() == null) {
                    throw new ValidacionException("Un ESTUDIANTE debe tener numeroControl");
                }
            }
            case DOCENTE, ADMINISTRADOR, ORGANIZADOR -> {
                if (usuario.getRfc() == null) {
                    throw new ValidacionException("Un " + usuario.getTipoUsuario() + " debe tener RFC");
                }
            }
            case INVITADO -> {
                // No exige documento
            }
        }
    }

    /** idActual es null al crear; al actualizar, se excluye al mismo usuario de la busqueda. */
    private void validarDuplicados(Usuario usuario, Long idActual) {
        String email = usuario.getEmail();
        String numeroControl = usuario.getNumeroControl();
        String rfc = usuario.getRfc();

        boolean emailRepetido = idActual == null
                ? usuarioRepository.existsByEmail(email)
                : usuarioRepository.existsByEmailAndIdNot(email, idActual);
        if (emailRepetido) {
            throw new ConflictoException("Ya existe un usuario con el email " + email);
        }

        if (numeroControl != null) {
            boolean repetido = idActual == null
                    ? usuarioRepository.existsByNumeroControl(numeroControl)
                    : usuarioRepository.existsByNumeroControlAndIdNot(numeroControl, idActual);
            if (repetido) {
                throw new ConflictoException("Ya existe un usuario con el numero de control " + numeroControl);
            }
        }

        if (rfc != null) {
            boolean repetido = idActual == null
                    ? usuarioRepository.existsByRfc(rfc)
                    : usuarioRepository.existsByRfcAndIdNot(rfc, idActual);
            if (repetido) {
                throw new ConflictoException("Ya existe un usuario con el RFC " + rfc);
            }
        }
    }
}
