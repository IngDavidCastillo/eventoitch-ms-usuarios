package mx.edu.itch.usuarios.exception;

/**
 * Una regla de negocio no se cumple (por ejemplo, ESTUDIANTE sin numeroControl). GlobalExceptionHandler responde 400 VALIDACION.
 */
public class ValidacionException extends RuntimeException {

    public ValidacionException(String message) {
        super(message);
    }
}
