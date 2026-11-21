package mx.edu.itch.usuarios.config;

import mx.edu.itch.usuarios.exception.DosPasosRequeridoException;

/**
 * Quien hace la peticion, segun su token JWT (o la llave interna).
 * Los controladores lo reciben con @AuthenticationPrincipal.
 *
 * @param usuarioId     id del perfil en ms-usuarios (null si es la llave interna)
 * @param username      claim "sub" del token
 * @param rol           ESTUDIANTE, DOCENTE, ADMINISTRADOR, ORGANIZADOR, INVITADO o INTERNO
 * @param faltaDosPasos su rol tiene el 2FA obligatorio (DOS_PASOS_OBLIGATORIO) y el token no trae dosPasos=true
 */
public record UsuarioAutenticado(Long usuarioId, String username, String rol, boolean faltaDosPasos) {

    /** Rol que se le da a quien llama con X-Api-Key-Interna (ms-autenticacion). */
    public static final String ROL_INTERNO = "INTERNO";

    /** Sesion sin pendientes de verificacion en dos pasos. */
    public UsuarioAutenticado(Long usuarioId, String username, String rol) {
        this(usuarioId, username, rol, false);
    }

    public static UsuarioAutenticado servicioInterno() {
        return new UsuarioAutenticado(null, "ms-autenticacion", ROL_INTERNO);
    }

    public boolean esAdministrador() {
        return "ADMINISTRADOR".equals(rol);
    }

    /**
     * Para lo que solo un ADMINISTRADOR puede hacer (editar a otro, cambiar el tipo de usuario...): true si es
     * ADMINISTRADOR con su sesion completa; si entro sin el codigo del 2FA lanza DosPasosRequeridoException (403).
     */
    public boolean actuaComoAdministrador() {
        if (!esAdministrador()) {
            return false;
        }
        if (faltaDosPasos) {
            throw new DosPasosRequeridoException();
        }
        return true;
    }

    public boolean esInterno() {
        return ROL_INTERNO.equals(rol);
    }
}
