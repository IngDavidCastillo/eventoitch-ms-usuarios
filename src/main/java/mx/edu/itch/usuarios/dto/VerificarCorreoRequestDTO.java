package mx.edu.itch.usuarios.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * POST /api/v1/usuarios/verificar-correo (publico).
 * usuario: con el que la persona inicia sesion (numero de control, RFC o email).
 */
@Getter
@Setter
@NoArgsConstructor
public class VerificarCorreoRequestDTO {

    @NotBlank(message = "es obligatorio")
    @Size(max = 120, message = "maximo 120 caracteres")
    private String usuario;

    @NotBlank(message = "es obligatorio")
    @Pattern(regexp = "^[0-9]{6}$", message = "son 6 numeros")
    private String codigo;
}
