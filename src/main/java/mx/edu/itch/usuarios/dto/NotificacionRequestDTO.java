package mx.edu.itch.usuarios.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Lo que se manda a POST /api/v1/notificaciones de ms-notificaciones (servicio de una companera).
 * Ademas del usuarioId se manda emailDestino con el correo ya resuelto.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificacionRequestDTO {

    private Long usuarioId;
    private String titulo;
    private String mensaje;
    private String tipoNotificacion;

    /**
     * Email ya resuelto (17-nov-2026). ms-notificaciones no puede pedirlo a GET /api/v1/usuarios/{id} sin token
     * (responde 401), asi que se lo mandamos directo.
     */
    private String emailDestino;
}
