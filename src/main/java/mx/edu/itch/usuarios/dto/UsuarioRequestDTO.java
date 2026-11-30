package mx.edu.itch.usuarios.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import mx.edu.itch.usuarios.entity.TipoUsuario;

/**
 * Datos que llegan en POST y PUT /api/v1/usuarios.
 * Las validaciones de formato van aqui; las reglas de negocio
 * (numeroControl o RFC segun el tipo, duplicados) van en UsuarioService.
 */
@Getter
@Setter
@NoArgsConstructor
public class UsuarioRequestDTO {

    @NotBlank(message = "es obligatorio")
    @Size(max = 80, message = "maximo 80 caracteres")
    private String nombre;

    @NotBlank(message = "es obligatorio")
    @Size(max = 120, message = "maximo 120 caracteres")
    private String apellidos;

    @Size(max = 20, message = "maximo 20 caracteres")
    private String numeroControl;

    @Size(max = 13, message = "maximo 13 caracteres")
    private String rfc;

    @NotBlank(message = "es obligatorio")
    @Email(message = "formato invalido")
    @Size(max = 120, message = "maximo 120 caracteres")
    private String email;

    @Pattern(regexp = "^[0-9]{10,15}$", message = "solo numeros, de 10 a 15 digitos")
    private String telefono;

    @Size(max = 500, message = "maximo 500 caracteres")
    private String fotografiaUrl;

    @NotNull(message = "es obligatorio")
    private TipoUsuario tipoUsuario;

    /**
     * Solo en POST (lo mandan ms-autenticacion con la llave interna o un ADMINISTRADOR): si la cuenta nace con
     * el correo ya verificado. Si no viene, queda sin verificar y se manda el codigo. En el PUT se ignora.
     */
    private Boolean emailVerificado;

    /**
     * Solo en POST y solo desde la llave interna (ms-autenticacion al arrancar): marca la cuenta como SUPER
     * ADMINISTRADOR. Un ADMINISTRADOR normal no lo puede poner y en el PUT se ignora.
     */
    private Boolean superAdministrador;
}
