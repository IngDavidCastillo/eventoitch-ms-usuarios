package mx.edu.itch.usuarios.client;

/**
 * Alerta de seguridad por correo (contrato, seccion 8, alertas 3 y 6).
 * Se publica dentro de la transaccion y NotificacionClient la manda cuando la transaccion ya se guardo.
 */
public record AlertaUsuarioEvent(Long usuarioId, String titulo, String mensaje) {
}
