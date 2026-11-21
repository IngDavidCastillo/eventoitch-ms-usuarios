package mx.edu.itch.usuarios.client;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import lombok.extern.slf4j.Slf4j;
import mx.edu.itch.usuarios.exception.ServicioNoDisponibleException;

/**
 * Manda SMS con un celular Android y la app "SMS Gateway for Android" (capcom6/android-sms-gateway). El SMS sale
 * del chip de ese celular, asi que llega a cualquier numero (demo, contrato seccion 7).
 * - Modo nube (por defecto): POST https://api.sms-gate.app/3rdparty/v1/messages
 * - Modo local (misma red Wi-Fi): POST http://IP-DEL-CELULAR:8080/message
 * Cuerpo: { "textMessage": { "text": "..." }, "phoneNumbers": ["+52..."] }, autenticacion basica con el usuario y la
 * contrasena que muestra la app (solo de variables de entorno: ANDROID_SMS_USUARIO y ANDROID_SMS_PASSWORD).
 */
@Slf4j
@Component
public class AndroidSmsClient {

    private final boolean configurado;
    private final String url;
    private final RestClient restClient;

    public AndroidSmsClient(@Value("${android-sms.url:https://api.sms-gate.app/3rdparty/v1/messages}") String url,
            @Value("${android-sms.usuario:}") String usuario,
            @Value("${android-sms.password:}") String password) {
        this.configurado = !url.isBlank() && !usuario.isBlank() && !password.isBlank();
        this.url = url;

        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(http);
        fabrica.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder()
                .requestFactory(fabrica)
                .defaultHeaders(h -> h.setBasicAuth(usuario, password))
                .build();
    }

    /** true si ya tiene la direccion, el usuario y la contrasena de la app. */
    public boolean isConfigurado() {
        return configurado;
    }

    /** Le pide al celular que mande el texto a ese numero (+52 y 10 digitos). */
    public void enviar(String telefono, String texto) {
        // ttl: si el celular esta apagado mas de 10 min ya no lo manda (el codigo venceria igual).
        // priority 100: sin las esperas entre mensajes que configura la app
        Map<String, Object> cuerpo = Map.of(
                "textMessage", Map.of("text", texto),
                "phoneNumbers", List.of(telefono),
                "ttl", 600,
                "priority", 100);
        try {
            restClient.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(cuerpo)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            log.warn("El celular de SMS no acepto el mensaje ({}): {}", e.getStatusCode().value(),
                    e.getResponseBodyAsString());
            if (e.getStatusCode().value() == 401) {
                throw new ServicioNoDisponibleException(
                        "El servidor de SMS rechazo el usuario o la contrasena (revisa ANDROID_SMS_USUARIO)");
            }
            throw new ServicioNoDisponibleException("No se pudo mandar el SMS, intenta de nuevo en un momento");
        } catch (RestClientException e) {
            log.warn("El celular de SMS no respondio: {}", e.getMessage());
            throw new ServicioNoDisponibleException(
                    "El celular que manda los SMS no respondio; revisa que este prendido y con la app abierta");
        }
    }
}
