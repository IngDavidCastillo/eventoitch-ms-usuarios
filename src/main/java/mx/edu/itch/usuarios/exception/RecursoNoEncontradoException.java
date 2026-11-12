package mx.edu.itch.usuarios.exception;

/**
 * El recurso pedido no existe. GlobalExceptionHandler responde 404 NO_ENCONTRADO.
 */
public class RecursoNoEncontradoException extends RuntimeException {

    public RecursoNoEncontradoException(String message) {
        super(message);
    }
}
