package mx.edu.itch.usuarios.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import mx.edu.itch.usuarios.exception.ServicioNoDisponibleException;

/** SmsClient contra un "Twilio Verify" falso en la misma maquina (sin internet ni cuenta real). */
class SmsClientTest {

    HttpServer twilio;
    final List<String> peticiones = new ArrayList<>();
    volatile int status = 201;
    volatile String respuesta = "{\"status\":\"pending\"}";

    @BeforeEach
    void arrancar() throws IOException {
        twilio = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        twilio.createContext("/", this::responder);
        twilio.start();
    }

    @AfterEach
    void parar() {
        twilio.stop(0);
    }

    private void responder(HttpExchange e) throws IOException {
        String cuerpo = new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        peticiones.add(e.getRequestURI().getPath() + " | " + e.getRequestHeaders().getFirst("Authorization")
                + " | " + cuerpo);
        byte[] salida = respuesta.getBytes(StandardCharsets.UTF_8);
        e.getResponseHeaders().add("Content-Type", "application/json");
        e.sendResponseHeaders(status, salida.length);
        e.getResponseBody().write(salida);
        e.close();
    }

    private SmsClient cliente(boolean activo) {
        return new SmsClient(activo, "ACprueba", "token-de-prueba", "VAprueba",
                "http://127.0.0.1:" + twilio.getAddress().getPort());
    }

    @Test
    void mandaElSmsConLasLlavesYElNumero() {
        cliente(true).enviarCodigo("+527471234567");

        assertThat(peticiones).hasSize(1);
        assertThat(peticiones.get(0))
                .startsWith("/v2/Services/VAprueba/Verifications | Basic ")
                .contains("To=%2B527471234567").contains("Channel=sms");
    }

    @Test
    void elCodigoEsCorrectoSiTwilioDiceApproved() {
        status = 200;
        respuesta = "{\"status\":\"approved\"}";

        assertThat(cliente(true).verificarCodigo("+527471234567", "123456")).isTrue();
        assertThat(peticiones.get(0)).startsWith("/v2/Services/VAprueba/VerificationCheck").contains("Code=123456");
    }

    @Test
    void unCodigoMaloOVencidoNoPasa() {
        status = 200;
        respuesta = "{\"status\":\"pending\"}";
        assertThat(cliente(true).verificarCodigo("+527471234567", "000000")).isFalse();

        status = 404;
        respuesta = "{\"message\":\"The requested resource was not found\"}";
        assertThat(cliente(true).verificarCodigo("+527471234567", "000000")).isFalse();
    }

    @Test
    void siTwilioFallaResponde503ConSuMensaje() {
        status = 400;
        respuesta = "{\"message\":\"Invalid parameter To\"}";

        assertThatThrownBy(() -> cliente(true).enviarCodigo("+52"))
                .isInstanceOf(ServicioNoDisponibleException.class)
                .hasMessageContaining("Invalid parameter To");
    }

    @Test
    void apagadoNoLlamaATwilio() {
        assertThatThrownBy(() -> cliente(false).enviarCodigo("+527471234567"))
                .isInstanceOf(ServicioNoDisponibleException.class)
                .hasMessage(SmsClient.APAGADO);
        assertThat(peticiones).isEmpty();
    }

    @Test
    void sinLasLlavesQuedaApagadoAunqueSmsActivoSeaTrue() {
        SmsClient sinLlaves = new SmsClient(true, "", "", "", "http://127.0.0.1:1");

        assertThat(sinLlaves.isActivo()).isFalse();
    }
}
