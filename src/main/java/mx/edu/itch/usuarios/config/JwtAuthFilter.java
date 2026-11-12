package mx.edu.itch.usuarios.config;

import java.io.IOException;
import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Lee el header "Authorization: Bearer ..." en cada peticion.
 * Si el token es valido, deja registrado quien es el usuario y su rol (ROLE_...).
 * Si no es valido, no corta la peticion aqui: Spring Security responde 401 al final
 * si la ruta lo necesita, usando el motivo que guardamos en el request.
 */
public class JwtAuthFilter extends OncePerRequestFilter {

    /** Nombre del atributo donde se guarda por que fallo el token (lo lee SecurityConfig). */
    public static final String ATRIBUTO_ERROR = "errorAutenticacion";

    private final JwtService jwtService;

    public JwtAuthFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        String header = request.getHeader("Authorization");
        boolean yaAutenticado = SecurityContextHolder.getContext().getAuthentication() != null;

        if (header != null && header.startsWith("Bearer ") && !yaAutenticado) {
            String token = header.substring(7).trim();
            try {
                UsuarioAutenticado usuario = jwtService.validar(token);
                var autoridades = List.of(new SimpleGrantedAuthority("ROLE_" + usuario.rol()));
                var autenticacion = new UsernamePasswordAuthenticationToken(usuario, null, autoridades);
                SecurityContextHolder.getContext().setAuthentication(autenticacion);
            } catch (ExpiredJwtException e) {
                request.setAttribute(ATRIBUTO_ERROR, "El token expiro, inicia sesion de nuevo");
            } catch (JwtException | IllegalArgumentException e) {
                request.setAttribute(ATRIBUTO_ERROR, "El token es invalido");
            }
        }
        chain.doFilter(request, response);
    }
}
