package mx.edu.itch.usuarios.client;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.client.RestClient;

import mx.edu.itch.usuarios.dto.NotificacionRequestDTO;

/**
 * Manda el correo de bienvenida a ms-notificaciones (companera) cuando se crea una cuenta.
 *
 * - ms-notificaciones se busca en Eureka por su nombre. Si no esta registrado (o Eureka esta apagado),
 *   NO se manda nada y la respuesta del registro avisa que el correo no fue enviado.
 * - Se manda despues de que el usuario ya quedo guardado (AFTER_COMMIT), para que ms-notificaciones
 *   lo encuentre cuando pida su email a GET /api/v1/usuarios/{id}.
 * - Va en otro hilo y con tiempo limite: si ms-notificaciones falla, el registro NO falla.
 */
@Component
public class NotificacionClient {

    /** spring.application.name de ms-notificaciones en Eureka. */
    public static final String SERVICIO = "ms-notificaciones";

    private static final Logger log = LoggerFactory.getLogger(NotificacionClient.class);

    private final ObjectProvider<DiscoveryClient> discovery;
    private final RestClient restClient;

    public NotificacionClient(ObjectProvider<DiscoveryClient> discovery) {
        this.discovery = discovery;
        SimpleClientHttpRequestFactory fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(Duration.ofSeconds(3));
        fabrica.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = RestClient.builder().requestFactory(fabrica).build();
    }

    /** true si ms-notificaciones esta registrado en Eureka en este momento. */
    public boolean disponible() {
        return instancia().isPresent();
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

    private void enviarBienvenida(Long usuarioId, String nombre) {
        Optional<ServiceInstance> destino = instancia();
        if (destino.isEmpty()) {
            log.warn("Correo de bienvenida NO enviado (usuario {}): {} no esta registrado en Eureka", usuarioId, SERVICIO);
            return;
        }
        URI url = destino.get().getUri().resolve("/api/notificaciones");
        NotificacionRequestDTO solicitud = NotificacionRequestDTO.builder()
                .usuarioId(usuarioId)
                .titulo("¡Bienvenido a EventoITCH!")
                .mensaje("Hola " + nombre + ",\n\nTu cuenta ha sido creada exitosamente en la plataforma EventoITCH. "
                        + "Ya puedes inscribirte a eventos y consultar la agenda.\n\nSaludos,\nEquipo EventoITCH")
                .tipoNotificacion("EMAIL")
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
