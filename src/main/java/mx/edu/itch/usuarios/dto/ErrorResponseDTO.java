package mx.edu.itch.usuarios.dto;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import lombok.Getter;

/**
 * Forma unica de todas las respuestas de error (contrato, seccion 4).
 */
@JsonPropertyOrder({ "timestamp", "status", "error", "message", "path", "detalles" })
@Getter
public class ErrorResponseDTO {

    private static final DateTimeFormatter FORMATO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private final String timestamp;
    private final int status;
    private final String error;
    private final String message;
    private final String path;
    private final List<String> detalles;

    public ErrorResponseDTO(int status, String error, String message, String path, List<String> detalles) {
        this.timestamp = LocalDateTime.now().format(FORMATO);
        this.status = status;
        this.error = error;
        this.message = message;
        this.path = path;
        this.detalles = detalles == null ? List.of() : detalles;
    }

    /**
     * Version en texto JSON, para los filtros de seguridad que responden
     * antes de llegar a los controladores.
     */
    public String toJson() {
        return "{\"timestamp\":\"" + timestamp + "\","
                + "\"status\":" + status + ","
                + "\"error\":\"" + escapar(error) + "\","
                + "\"message\":\"" + escapar(message) + "\","
                + "\"path\":\"" + escapar(path) + "\","
                + "\"detalles\":[]}";
    }

    private static String escapar(String texto) {
        if (texto == null) {
            return "";
        }
        return texto.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
