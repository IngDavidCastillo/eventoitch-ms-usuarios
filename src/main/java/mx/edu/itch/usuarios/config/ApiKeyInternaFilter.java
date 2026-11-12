package mx.edu.itch.usuarios.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Autentica a ms-autenticacion cuando llama con el header X-Api-Key-Interna
 * (registro, revisar estado en el login y compensacion). Recibe el rol INTERNO.
 */
public class ApiKeyInternaFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Api-Key-Interna";

    private final byte[] llaveEsperada;

    public ApiKeyInternaFilter(String llaveInterna) {
        if (llaveInterna == null || llaveInterna.isBlank()) {
            throw new IllegalStateException("Falta la variable de entorno INTERNAL_API_KEY");
        }
        this.llaveEsperada = llaveInterna.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        String llaveRecibida = request.getHeader(HEADER);
        boolean yaAutenticado = SecurityContextHolder.getContext().getAuthentication() != null;

        if (llaveRecibida != null && !yaAutenticado) {
            // MessageDigest.isEqual compara en tiempo constante (no da pistas a quien adivina la llave)
            if (MessageDigest.isEqual(llaveEsperada, llaveRecibida.getBytes(StandardCharsets.UTF_8))) {
                UsuarioAutenticado interno = UsuarioAutenticado.servicioInterno();
                var autoridades = List.of(new SimpleGrantedAuthority("ROLE_" + UsuarioAutenticado.ROL_INTERNO));
                var autenticacion = new UsernamePasswordAuthenticationToken(interno, null, autoridades);
                SecurityContextHolder.getContext().setAuthentication(autenticacion);
            } else {
                request.setAttribute(JwtAuthFilter.ATRIBUTO_ERROR, "La llave interna es invalida");
            }
        }
        chain.doFilter(request, response);
    }
}
