package mx.edu.itch.usuarios.exception;

/**
 * Un servicio externo del que dependemos no respondio (o no esta activo). GlobalExceptionHandler responde
 * 503 SERVICIO_NO_DISPONIBLE (contrato, seccion 4).
 */
public class ServicioNoDisponibleException extends RuntimeException {

    public ServicioNoDisponibleException(String message) {
        super(message);
    }
}
