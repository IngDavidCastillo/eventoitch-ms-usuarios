package mx.edu.itch.usuarios.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import mx.edu.itch.usuarios.entity.EstadoUsuario;

/**
 * Cuerpo de PATCH /api/v1/usuarios/{id}/estado, por ejemplo { "estado": "INACTIVO" }.
 */
@Getter
@Setter
@NoArgsConstructor
public class UsuarioEstadoRequestDTO {

    @NotNull(message = "es obligatorio")
    private EstadoUsuario estado;
}
