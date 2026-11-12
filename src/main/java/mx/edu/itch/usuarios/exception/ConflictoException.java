package mx.edu.itch.usuarios.exception;

/**
 * Duplicado (email, numeroControl, RFC). GlobalExceptionHandler responde 409 CONFLICTO.
 */
public class ConflictoException extends RuntimeException {

    public ConflictoException(String message) {
        super(message);
    }
}
