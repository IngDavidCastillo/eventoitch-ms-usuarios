package mx.edu.itch.usuarios.config;

import java.io.IOException;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import mx.edu.itch.usuarios.dto.ErrorResponseDTO;

/**
 * Limite por IP de las rutas publicas para verificar el correo (contrato, seccion 7): verificar y reenviar juntas,
 * 20 peticiones cada 15 minutos por IP. Frena a quien quiera adivinar el codigo de 6 digitos probando muchas cuentas.
 * Si se pasa, responde 429 DEMASIADAS_PETICIONES con Retry-After y no llega al controller.
 *
 * La IP es la de la conexion. Solo si CONFIAR_PROXY=true (con Gateway o proxy delante) se usa el primer valor de
 * X-Forwarded-For; si no, cualquiera podria inventarse ese header para saltarse el limite.
 */
@Component
public class LimiteIpFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(LimiteIpFilter.class);

    static final Set<String> RUTAS = Set.of("/api/v1/usuarios/verificar-correo",
            "/api/v1/usuarios/verificar-correo/reenviar");
    static final int MAXIMO = 20;
    static final long VENTANA_SEGUNDOS = 900;

    private final Limitador limitador;
    private final boolean activo;
    private final boolean confiarProxy;

    public LimiteIpFilter(Limitador limitador, @Value("${seguridad.limite-ip.activo:true}") boolean activo,
            @Value("${seguridad.limite-ip.confiar-proxy:false}") boolean confiarProxy) {
        this.limitador = limitador;
        this.activo = activo;
        this.confiarProxy = confiarProxy;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !activo || !"POST".equals(request.getMethod()) || !RUTAS.contains(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String ip = ip(request);
        long espera = limitador.intentar("verificar-correo|" + ip, MAXIMO, VENTANA_SEGUNDOS);
        if (espera > 0) {
            log.warn("Limite por IP: {} hizo mas de {} peticiones para verificar el correo en {} s", ip, MAXIMO,
                    VENTANA_SEGUNDOS);
            String mensaje = "Demasiados intentos desde tu red, espera "
                    + (espera >= 120 ? (espera + 59) / 60 + " minutos" : espera + " segundos") + " e intenta de nuevo";
            ErrorResponseDTO cuerpo = new ErrorResponseDTO(429, "DEMASIADAS_PETICIONES", mensaje,
                    request.getRequestURI(), null);
            response.setStatus(429);
            response.setHeader("Retry-After", String.valueOf(espera));
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(cuerpo.toJson());
            return;
        }
        chain.doFilter(request, response);
    }

    private String ip(HttpServletRequest request) {
        if (confiarProxy) {
            String reenviada = request.getHeader("X-Forwarded-For");
            if (reenviada != null && !reenviada.isBlank()) {
                return reenviada.split(",")[0].trim();
            }
        }
        return request.getRemoteAddr();
    }
}
