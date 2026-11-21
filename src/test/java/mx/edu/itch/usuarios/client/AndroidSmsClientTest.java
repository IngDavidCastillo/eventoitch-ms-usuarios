package mx.edu.itch.usuarios.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import mx.edu.itch.usuarios.exception.ServicioNoDisponibleException;

/** AndroidSmsClient contra una app "SMS Gateway for Android" falsa en la misma maquina. */
class AndroidSmsClientTest {

    HttpServer celular;
    final List<String> peticiones = new ArrayList<>();
    volatile int status = 202;

    @BeforeEach
    void arrancar() throws IOException {
        celular = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        celular.createContext("/", this::responder);
        celular.start();
    }

    @AfterEach
    void parar() {
        celular.stop(0);
    }

    private void responder(HttpExchange e) throws IOException {
        String cuerpo = new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        peticiones.add(e.getRequestURI().getPath() + " | " + e.getRequestHeaders().getFirst("Authorization")
                + " | " + cuerpo);
        byte[] salida = "{\"id\":\"abc\",\"state\":\"Pending\"}".getBytes(StandardCharsets.UTF_8);
        e.getResponseHeaders().add("Content-Type", "application/json");
        e.sendResponseHeaders(status, salida.length);
        e.getResponseBody().write(salida);
        e.close();
    }

    private AndroidSmsClient cliente() {
        return new AndroidSmsClient("http://127.0.0.1:" + celular.getAddress().getPort() + "/3rdparty/v1/messages",
                "usuario", "clave");
    }

    @Test
    void mandaElTextoConElFormatoDeLaApp() {
        cliente().enviar("+527471234567", "Tu codigo de EventoITCH es 123456");

        String basic = "Basic " + Base64.getEncoder().encodeToString("usuario:clave".getBytes(StandardCharsets.UTF_8));
        assertThat(peticiones).hasSize(1);
        assertThat(peticiones.get(0))
                .startsWith("/3rdparty/v1/messages | " + basic)
                .contains("\"textMessage\":{\"text\":\"Tu codigo de EventoITCH es 123456\"}")
                .contains("\"phoneNumbers\":[\"+527471234567\"]");
    }

    @Test
    void siLaAppRechazaLaClaveResponde503ConElMotivo() {
        status = 401;

        assertThatThrownBy(() -> cliente().enviar("+527471234567", "hola"))
                .isInstanceOf(ServicioNoDisponibleException.class)
                .hasMessageContaining("usuario o la contrasena");
    }

    @Test
    void siElCelularNoRespondeResponde503() {
        AndroidSmsClient apagado = new AndroidSmsClient("http://127.0.0.1:1/message", "usuario", "clave");

        assertThatThrownBy(() -> apagado.enviar("+527471234567", "hola"))
                .isInstanceOf(ServicioNoDisponibleException.class)
                .hasMessageContaining("prendido");
    }

    @Test
    void sinUsuarioNoQuedaConfigurado() {
        assertThat(new AndroidSmsClient("https://api.sms-gate.app/3rdparty/v1/messages", "", "").isConfigurado())
                .isFalse();
    }
}
