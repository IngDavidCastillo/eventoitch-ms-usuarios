package mx.edu.itch.usuarios.client;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Pregunta a ms-autenticacion si la sesion del token sigue activa (GET /api/v1/auth/validar), igual que ms-agenda.
 * Asi ms-usuarios rechaza un token de una sesion cerrada (logout) o cerrada por inactividad,
 * y cada uso del token aqui cuenta como actividad (ms-autenticacion la renueva al validar).
 */
@Component
public class AuthClient {

    private final RestClient restClient;

    public AuthClient(@Value("${auth.url}") String authUrl) {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(http);
        fabrica.setReadTimeout(Duration.ofSeconds(10));

        this.restClient = RestClient.builder()
                .baseUrl(authUrl)
                .requestFactory(fabrica)
                .build();
    }

    /**
     * @return null si la sesion esta activa; si no, el motivo que se manda en el 401
     */
    @SuppressWarnings("unchecked")
    public String revisarSesion(String authorization) {
        try {
            restClient.get()
                    .uri("/api/v1/auth/validar")
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .retrieve()
                    .toBodilessEntity();
            return null;
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 401) {
                // Se reenvia el mensaje de ms-autenticacion (sesion cerrada, inactividad, etc.)
                try {
                    Map<String, Object> cuerpo = e.getResponseBodyAs(Map.class);
                    Object mensaje = cuerpo == null ? null : cuerpo.get("message");
                    if (mensaje != null) {
                        return mensaje.toString();
                    }
                } catch (RuntimeException ignorada) {
                    // El cuerpo no era el JSON de error del contrato
                }
                return "La sesion ya no es valida, inicia sesion de nuevo";
            }
            return "No se pudo validar la sesion: ms-autenticacion respondio con error " + e.getStatusCode().value();
        } catch (RestClientException e) {
            return "No se pudo validar la sesion: ms-autenticacion no responde";
        }
    }
}
