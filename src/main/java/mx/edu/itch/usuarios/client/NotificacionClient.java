package mx.edu.itch.usuarios.client;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.client.RestClient;

import mx.edu.itch.usuarios.dto.NotificacionRequestDTO;
import mx.edu.itch.usuarios.entity.Usuario;
import mx.edu.itch.usuarios.repository.UsuarioRepository;

/**
 * Manda el correo de bienvenida a ms-notificaciones (companera) cuando se crea una cuenta.
 *
 * - ms-notificaciones se busca en Eureka por su nombre. Si no esta registrado (o Eureka esta apagado),
 *   NO se manda nada y la respuesta del registro avisa que el correo no fue enviado.
 * - Se manda despues de que el usuario ya quedo guardado (AFTER_COMMIT), para que ms-notificaciones
 *   lo encuentre. El email se le manda ya resuelto en emailDestino (ella no puede pedirlo sin token).
 * - Va en otro hilo y con tiempo limite: si ms-notificaciones falla, el registro NO falla.
 */
@Component
public class NotificacionClient {

    /** spring.application.name de ms-notificaciones en Eureka. */
    public static final String SERVICIO = "ms-notificaciones";

    private static final Logger log = LoggerFactory.getLogger(NotificacionClient.class);

    private final ObjectProvider<DiscoveryClient> discovery;
    private final RestClient restClient;

    private final boolean alertasActivas;
    private final UsuarioRepository usuarioRepository;

    public NotificacionClient(ObjectProvider<DiscoveryClient> discovery,
            @Value("${alertas.seguridad:true}") boolean alertasActivas, UsuarioRepository usuarioRepository) {
        this.discovery = discovery;
        this.alertasActivas = alertasActivas;
        this.usuarioRepository = usuarioRepository;
        SimpleClientHttpRequestFactory fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(Duration.ofSeconds(3));
        fabrica.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = RestClient.builder().requestFactory(fabrica).build();
    }

    /** true si ms-notificaciones esta registrado en Eureka en este momento. */
    public boolean disponible() {
        return instancia().isPresent();
    }

    /**
     * El email del usuario, para mandarlo en emailDestino: ms-notificaciones no puede pedirlo a
     * GET /api/v1/usuarios/{id} porque esa ruta exige token y en estos correos no hay sesion (le responde 401).
     */
    private String emailDe(Long usuarioId) {
        try {
            return usuarioRepository.findById(usuarioId).map(Usuario::getEmail).orElse(null);
        } catch (RuntimeException e) {
            log.warn("No se pudo leer el email del usuario {} para el correo: {}", usuarioId, e.getMessage());
            return null;
        }
    }

    private Optional<ServiceInstance> instancia() {
        try {
            DiscoveryClient cliente = discovery.getIfAvailable();
            if (cliente == null) {
                return Optional.empty();
            }
            List<ServiceInstance> instancias = cliente.getInstances(SERVICIO);
            return instancias == null || instancias.isEmpty() ? Optional.empty() : Optional.of(instancias.get(0));
        } catch (Exception e) {
            log.warn("No se pudo consultar Eureka para {}: {}", SERVICIO, e.getMessage());
            return Optional.empty();
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void alCrearUsuario(UsuarioCreadoEvent evento) {
        CompletableFuture.runAsync(() -> enviarBienvenida(evento.usuarioId(), evento.nombre()));
    }

    /**
     * Alertas de seguridad 3 y 6 (rol o estado cambiado, nuevo administrador).
     * Tambien despues de guardar, en otro hilo; si falla, el cambio NO falla. ALERTAS_SEGURIDAD=false las apaga.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void alAlertar(AlertaUsuarioEvent evento) {
        if (!alertasActivas) {
            return;
        }
        CompletableFuture.runAsync(() -> enviar(evento.usuarioId(), evento.titulo(), evento.mensaje(),
                evento.emailDestino()));
    }

    /**
     * Codigo de 6 digitos para confirmar el correo (contrato, seccion 7). Se manda siempre, aunque
     * ALERTAS_SEGURIDAD=false: sin el codigo la persona no puede iniciar sesion. Va al correo del evento
     * (el nuevo, si lo acaba de cambiar).
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void alPedirCodigo(CodigoCorreoEvent evento) {
        String saludo = evento.bienvenida()
                ? "Hola " + evento.nombre() + ",\n\nTu cuenta de EventoITCH ya está creada. Para poder iniciar sesión, "
                        + "confirma tu correo con este código:"
                : "Hola " + evento.nombre() + ",\n\nPara confirmar tu correo en EventoITCH escribe este código:";
        String mensaje = saludo + "\n\n" + evento.codigo() + "\n\nVence en " + evento.minutos()
                + " minutos y solo sirve una vez. Si no fuiste tú, ignora este correo.\n\nEquipo EventoITCH";
        CompletableFuture.runAsync(() -> enviar(evento.usuarioId(), "Tu código para confirmar tu correo: "
                + evento.codigo(), mensaje, evento.email()));
    }

    private void enviar(Long usuarioId, String titulo, String mensaje, String emailDestino) {
        Optional<ServiceInstance> destino = instancia();
        if (destino.isEmpty()) {
            log.warn("Alerta \"{}\" NO enviada (usuario {}): {} no esta registrado en Eureka", titulo, usuarioId,
                    SERVICIO);
            return;
        }
        URI url = destino.get().getUri().resolve("/api/v1/notificaciones");
        NotificacionRequestDTO solicitud = NotificacionRequestDTO.builder()
                .usuarioId(usuarioId)
                .titulo(titulo)
                .mensaje(CorreoHtml.desdeTexto(mensaje)) // ms-notificaciones lo manda como HTML
                .tipoNotificacion("EMAIL")
                .emailDestino(emailDestino != null ? emailDestino : emailDe(usuarioId))
                .build();
        try {
            restClient.post().uri(url).contentType(MediaType.APPLICATION_JSON).body(solicitud).retrieve()
                    .toBodilessEntity();
            log.info("Alerta \"{}\" enviada a {} para el usuario {}", titulo, SERVICIO, usuarioId);
        } catch (Exception e) {
            log.warn("Alerta \"{}\" NO enviada (usuario {}): {} respondio con error: {}", titulo, usuarioId, SERVICIO,
                    e.getMessage());
        }
    }

    private void enviarBienvenida(Long usuarioId, String nombre) {
        Optional<ServiceInstance> destino = instancia();
        if (destino.isEmpty()) {
            log.warn("Correo de bienvenida NO enviado (usuario {}): {} no esta registrado en Eureka", usuarioId, SERVICIO);
            return;
        }
        URI url = destino.get().getUri().resolve("/api/v1/notificaciones");
        NotificacionRequestDTO solicitud = NotificacionRequestDTO.builder()
                .usuarioId(usuarioId)
                .titulo("¡Bienvenido a EventoITCH!")
                // ms-notificaciones lo manda como HTML (el nombre va escapado)
                .mensaje(CorreoHtml.desdeTexto("Hola " + nombre + ",\n\nTu cuenta ha sido creada exitosamente en la "
                        + "plataforma EventoITCH. Ya puedes inscribirte a eventos y consultar la agenda.\n\n"
                        + "Saludos,\nEquipo EventoITCH"))
                .tipoNotificacion("EMAIL")
                .emailDestino(emailDe(usuarioId))
                .build();
        try {
            restClient.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(solicitud)
                    .retrieve()
                    .toBodilessEntity();
            log.info("Correo de bienvenida enviado a {} para el usuario {}", SERVICIO, usuarioId);
        } catch (Exception e) {
            log.warn("Correo de bienvenida NO enviado (usuario {}): {} respondio con error: {}", usuarioId, SERVICIO,
                    e.getMessage());
        }
    }
}
