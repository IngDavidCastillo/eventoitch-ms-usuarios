package mx.edu.itch.usuarios.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import mx.edu.itch.usuarios.entity.EstadoUsuario;
import mx.edu.itch.usuarios.entity.TipoUsuario;

/**
 * Lo que devuelve la API de un usuario (contrato, seccion 7).
 */
@JsonPropertyOrder({ "id", "nombre", "apellidos", "numeroControl", "rfc", "email", "telefono",
        "fotografiaUrl", "tipoUsuario", "estado", "emailVerificado", "superAdministrador" })
@Getter
@Setter
@NoArgsConstructor
public class UsuarioResponseDTO {

    private Long id;
    private String nombre;
    private String apellidos;
    private String numeroControl;
    private String rfc;
    private String email;
    private String telefono;
    private String fotografiaUrl;
    private TipoUsuario tipoUsuario;
    private EstadoUsuario estado;
    /** false mientras no confirme su correo con el codigo (no puede iniciar sesion). */
    private boolean emailVerificado;

    /** true si es el SUPER ADMINISTRADOR (el de arranque); ningun otro administrador lo puede modificar. */
    private boolean superAdministrador;

    /** Solo al crear una cuenta: si se mando o no el correo de bienvenida. En las demas respuestas no aparece. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String avisoCorreo;
}
