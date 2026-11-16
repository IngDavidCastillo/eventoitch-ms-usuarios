package mx.edu.itch.usuarios.client;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** ms-notificaciones manda el mensaje como HTML: las alertas de texto se convierten aqui. */
class CorreoHtmlTest {

    @Test
    void parrafosSaltosYAcentos() {
        String html = CorreoHtml.desdeTexto("Hola Ana,\n\nTu contraseña cambió.\nDesde: Chrome\n\nEquipo EventoITCH");

        assertThat(html).isEqualTo("<p>Hola Ana,</p><p>Tu contrase&#241;a cambi&#243;.<br>Desde: Chrome</p><p>Equipo EventoITCH</p>");
    }

    @Test
    void elTextoNoPuedeMeterHtml() {
        String html = CorreoHtml.desdeTexto("Navegador: <script>x</script> & <a href='http://malo.test'>clic</a>");

        assertThat(html).doesNotContain("<script>", "<a ").contains("&lt;script&gt;", "&amp;", "&#39;");
    }

    @Test
    void textoVacio() {
        assertThat(CorreoHtml.desdeTexto(null)).isEmpty();
        assertThat(CorreoHtml.desdeTexto("  ")).isEmpty();
    }
}
