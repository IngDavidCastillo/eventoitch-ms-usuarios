package mx.edu.itch.usuarios.client;

/** Se publica cuando se crea (o se reactiva) una cuenta. */
public record UsuarioCreadoEvent(Long usuarioId, String nombre) {
}
