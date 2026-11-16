package mx.edu.itch.usuarios.client;

/**
 * ms-notificaciones (Jashia) manda el campo "mensaje" como HTML (confirmado el 16-nov-2026).
 * (Misma clase que en ms-autenticacion; cada micro tiene su copia porque no comparten codigo.)
 * - escapar(): todo dato que viene de una persona (nombre, usuario, navegador) se escapa para que nadie pueda
 *   meter HTML o enlaces falsos en el correo. Los acentos y la n con tilde salen como entidades (&#241;)
 *   para que se vean bien aunque cambie la codificacion.
 * - desdeTexto(): convierte un texto normal (las alertas de seguridad) en HTML: escapa todo, una linea en
 *   blanco es un parrafo nuevo y un salto simple es un salto de linea.
 */
public final class CorreoHtml {

    private CorreoHtml() {
    }

    public static String escapar(String texto) {
        if (texto == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(texto.length() + 16);
        texto.codePoints().forEach(c -> {
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                case '\'' -> sb.append("&#39;");
                default -> {
                    if (c > 127) {
                        sb.append("&#").append(c).append(';');
                    } else {
                        sb.appendCodePoint(c);
                    }
                }
            }
        });
        return sb.toString();
    }

    /** Enlace clicable; la URL la arma el sistema (FRONT_URL + token base64url), igual se escapa. */
    public static String enlace(String url, String texto) {
        return "<a href=\"" + escapar(url) + "\">" + texto + "</a>";
    }

    /** Texto normal a HTML: "\n\n" separa parrafos y "\n" es un salto de linea. */
    public static String desdeTexto(String texto) {
        if (texto == null || texto.isBlank()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String parrafo : texto.strip().replace("\r\n", "\n").split("\n\\s*\n")) {
            sb.append("<p>").append(escapar(parrafo.strip()).replace("\n", "<br>")).append("</p>");
        }
        return sb.toString();
    }
}
