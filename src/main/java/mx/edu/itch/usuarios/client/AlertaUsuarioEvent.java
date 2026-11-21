package mx.edu.itch.usuarios.client;

/**
 * Alerta de seguridad por correo (contrato, seccion 8, alertas 3 y 6).
 * Se publica dentro de la transaccion y NotificacionClient la manda cuando la transaccion ya se guardo.
 *
 * @param emailDestino a donde se manda; null = el email actual del usuario. Se usa para avisar al correo
 *                     anterior cuando alguien cambia su correo.
 */
public record AlertaUsuarioEvent(Long usuarioId, String titulo, String mensaje, String emailDestino) {

    public AlertaUsuarioEvent(Long usuarioId, String titulo, String mensaje) {
        this(usuarioId, titulo, mensaje, null);
    }
}
