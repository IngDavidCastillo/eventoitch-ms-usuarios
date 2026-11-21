package mx.edu.itch.usuarios.exception;

import lombok.Getter;

/**
 * Se pidieron demasiados codigos seguidos. GlobalExceptionHandler responde 429 DEMASIADAS_PETICIONES
 * con el header Retry-After (segundos que faltan).
 */
@Getter
public class DemasiadasPeticionesException extends RuntimeException {

    private final long segundos;

    public DemasiadasPeticionesException(String message, long segundos) {
        super(message);
        this.segundos = segundos;
    }
}
