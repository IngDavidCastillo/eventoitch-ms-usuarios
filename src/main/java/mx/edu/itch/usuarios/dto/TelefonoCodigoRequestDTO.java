package mx.edu.itch.usuarios.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** POST /usuarios/{id}/telefono/verificar: el codigo que llego por SMS (demo con Twilio Verify). */
@Getter
@Setter
@NoArgsConstructor
public class TelefonoCodigoRequestDTO {

    @NotBlank(message = "Escribe el codigo que te llego por SMS")
    @Pattern(regexp = "\\d{4,10}", message = "El codigo son solo numeros")
    private String codigo;
}
