package mx.edu.itch.usuarios.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Lo que se manda a POST /api/notificaciones de ms-notificaciones (servicio de una companera).
 * Ella saca el email del usuario llamando a GET /api/v1/usuarios/{id} de este microservicio.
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
}
