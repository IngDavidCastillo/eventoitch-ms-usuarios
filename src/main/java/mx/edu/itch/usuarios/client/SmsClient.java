package mx.edu.itch.usuarios.client;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import lombok.extern.slf4j.Slf4j;
import mx.edu.itch.usuarios.exception.DemasiadasPeticionesException;
import mx.edu.itch.usuarios.exception.ServicioNoDisponibleException;

/**
 * Verificacion del telefono por SMS con Twilio Verify (demo, contrato seccion 7). Twilio genera, manda y revisa
 * el codigo: aqui no se guarda. Se usa su API REST directo (sin la libreria de Twilio):
 * - POST /v2/Services/{TWILIO_VERIFY_SID}/Verifications      { To, Channel=sms } -> manda el SMS
 * - POST /v2/Services/{TWILIO_VERIFY_SID}/VerificationCheck  { To, Code }        -> status "approved" si coincide
 * Autenticacion basica con TWILIO_ACCOUNT_SID y TWILIO_AUTH_TOKEN (solo de variables de entorno).
 * SMS_ACTIVO=false (por defecto) lo apaga: los endpoints responden 503.
 */
@Slf4j
@Component
public class SmsClient {

    public static final String APAGADO = "La verificacion por SMS no esta activa";

    private final boolean activo;
    private final String verifySid;
    private final RestClient restClient;

    public SmsClient(@Value("${sms.activo:false}") boolean activo,
            @Value("${twilio.account-sid:}") String accountSid,
            @Value("${twilio.auth-token:}") String authToken,
            @Value("${twilio.verify-sid:}") String verifySid,
            @Value("${twilio.verify-url:https://verify.twilio.com}") String verifyUrl) {
        boolean completo = !accountSid.isBlank() && !authToken.isBlank() && !verifySid.isBlank();
        if (activo && !completo) {
            log.warn("SMS_ACTIVO=true pero faltan TWILIO_ACCOUNT_SID, TWILIO_AUTH_TOKEN o TWILIO_VERIFY_SID: "
                    + "la verificacion por SMS queda apagada");
        }
        this.activo = activo && completo;
        this.verifySid = verifySid;

        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(http);
        fabrica.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder()
                .baseUrl(verifyUrl)
                .requestFactory(fabrica)
                .defaultHeaders(h -> h.setBasicAuth(accountSid, authToken))
                .build();
    }

    public boolean isActivo() {
        return activo;
    }

    /** 503 "La verificacion por SMS no esta activa" si SMS_ACTIVO=false o faltan las llaves de Twilio. */
    public void revisarActivo() {
        if (!activo) {
            throw new ServicioNoDisponibleException(APAGADO);
        }
    }

    /** Pide a Twilio que mande el codigo por SMS a ese telefono (+52 y 10 digitos). */
    public void enviarCodigo(String telefono) {
        revisarActivo();
        MultiValueMap<String, String> datos = new LinkedMultiValueMap<>();
        datos.add("To", telefono);
        datos.add("Channel", "sms");
        try {
            restClient.post()
                    .uri("/v2/Services/{sid}/Verifications", verifySid)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(datos)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 429) {
                throw new DemasiadasPeticionesException(
                        "Twilio no deja mandar mas codigos a ese numero por ahora, intenta mas tarde", 600);
            }
            log.warn("Twilio no mando el SMS ({}): {}", e.getStatusCode().value(), mensajeDe(e));
            throw new ServicioNoDisponibleException("No se pudo mandar el SMS: " + mensajeDe(e));
        } catch (RestClientException e) {
            log.warn("Twilio no respondio al mandar el SMS: {}", e.getMessage());
            throw new ServicioNoDisponibleException("Twilio no respondio, intenta de nuevo en un momento");
        }
    }

    /** @return true si el codigo coincide (Twilio responde status "approved"). */
    @SuppressWarnings("unchecked")
    public boolean verificarCodigo(String telefono, String codigo) {
        revisarActivo();
        MultiValueMap<String, String> datos = new LinkedMultiValueMap<>();
        datos.add("To", telefono);
        datos.add("Code", codigo);
        try {
            Map<String, Object> r = restClient.post()
                    .uri("/v2/Services/{sid}/VerificationCheck", verifySid)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(datos)
                    .retrieve()
                    .body(Map.class);
            return r != null && "approved".equals(r.get("status"));
        } catch (RestClientResponseException e) {
            // 404: el codigo ya vencio (10 min en Twilio), ya se uso o nunca se pidio
            if (e.getStatusCode().value() == 404) {
                return false;
            }
            if (e.getStatusCode().value() == 429) {
                throw new DemasiadasPeticionesException("Demasiados intentos con ese codigo, pide otro", 600);
            }
            log.warn("Twilio no reviso el codigo ({}): {}", e.getStatusCode().value(), mensajeDe(e));
            throw new ServicioNoDisponibleException("No se pudo revisar el codigo: " + mensajeDe(e));
        } catch (RestClientException e) {
            log.warn("Twilio no respondio al revisar el codigo: {}", e.getMessage());
            throw new ServicioNoDisponibleException("Twilio no respondio, intenta de nuevo en un momento");
        }
    }

    @SuppressWarnings("unchecked")
    private static String mensajeDe(RestClientResponseException e) {
        try {
            Map<String, Object> cuerpo = e.getResponseBodyAs(Map.class);
            Object mensaje = cuerpo == null ? null : cuerpo.get("message");
            return mensaje != null ? mensaje.toString() : "error " + e.getStatusCode().value();
        } catch (RuntimeException ignorada) {
            return "error " + e.getStatusCode().value();
        }
    }
}
