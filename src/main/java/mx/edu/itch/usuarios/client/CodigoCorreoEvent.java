package mx.edu.itch.usuarios.client;

/**
 * Codigo de 6 digitos para confirmar el correo (contrato, seccion 7, "Verificacion del correo").
 * Se publica dentro de la transaccion y NotificacionClient lo manda cuando ya se guardo.
 *
 * @param email      a donde se manda (el correo nuevo, si lo acaba de cambiar)
 * @param bienvenida true si es una cuenta recien creada (el correo tambien da la bienvenida)
 */
public record CodigoCorreoEvent(Long usuarioId, String nombre, String email, String codigo, int minutos,
        boolean bienvenida) {
}
