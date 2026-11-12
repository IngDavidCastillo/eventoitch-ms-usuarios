package mx.edu.itch.usuarios.exception;

/**
 * El token es valido pero no tiene permiso para esta accion. GlobalExceptionHandler responde 403 SIN_PERMISO.
 */
public class SinPermisoException extends RuntimeException {

    public SinPermisoException(String message) {
        super(message);
    }
}
