package mx.edu.itch.usuarios.config;

/**
 * Quien hace la peticion, segun su token JWT (o la llave interna).
 * Los controladores lo reciben con @AuthenticationPrincipal.
 *
 * @param usuarioId id del perfil en ms-usuarios (null si es la llave interna)
 * @param username  claim "sub" del token
 * @param rol       ESTUDIANTE, DOCENTE, ADMINISTRADOR, ORGANIZADOR, INVITADO o INTERNO
 */
public record UsuarioAutenticado(Long usuarioId, String username, String rol) {

    /** Rol que se le da a quien llama con X-Api-Key-Interna (ms-autenticacion). */
    public static final String ROL_INTERNO = "INTERNO";

    public static UsuarioAutenticado servicioInterno() {
        return new UsuarioAutenticado(null, "ms-autenticacion", ROL_INTERNO);
    }

    public boolean esAdministrador() {
        return "ADMINISTRADOR".equals(rol);
    }

    public boolean esInterno() {
        return ROL_INTERNO.equals(rol);
    }
}
