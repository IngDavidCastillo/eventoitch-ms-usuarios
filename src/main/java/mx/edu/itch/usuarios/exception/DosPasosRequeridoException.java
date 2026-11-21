package mx.edu.itch.usuarios.exception;

import mx.edu.itch.usuarios.config.DosPasosObligatorio;

/**
 * Un ADMINISTRADOR (rol con 2FA obligatorio) entro sin el codigo de la verificacion en dos pasos e intenta algo
 * que solo un ADMINISTRADOR puede hacer. GlobalExceptionHandler responde 403 DOS_PASOS_REQUERIDO.
 */
public class DosPasosRequeridoException extends RuntimeException {

    public DosPasosRequeridoException() {
        super(DosPasosObligatorio.MENSAJE);
    }
}
