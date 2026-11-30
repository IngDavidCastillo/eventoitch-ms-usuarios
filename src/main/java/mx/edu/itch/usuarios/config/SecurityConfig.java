package mx.edu.itch.usuarios.config;

import java.io.IOException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import mx.edu.itch.usuarios.client.AuthClient;
import mx.edu.itch.usuarios.dto.ErrorResponseDTO;

/**
 * Reglas de seguridad de ms-usuarios (contrato, secciones 5 y 7).
 * Sin sesiones: cada peticion trae su token JWT o la llave interna.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String ADMIN = "ADMINISTRADOR";
    private static final String INTERNO = UsuarioAutenticado.ROL_INTERNO;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, JwtService jwtService, AuthClient authClient,
            @Value("${internal.api-key}") String llaveInterna,
            @Value("${auth.validar-sesion:true}") boolean validarSesion) throws Exception {

        http
            .cors(Customizer.withDefaults()) // usa el CorsConfigurationSource de CorsConfig
            .csrf(AbstractHttpConfigurer::disable)
            .httpBasic(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(e -> e
                .authenticationEntryPoint(noAutenticado())
                .accessDeniedHandler(sinPermiso()))
            .authorizeHttpRequests(auth -> auth
                // Publico
                // Swagger (documentacion de la API): publico; se apaga con SWAGGER_HABILITADO=false
                .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**").permitAll()
                .requestMatchers("/actuator/health", "/actuator/health/**", "/error").permitAll()
                // Ver la foto de perfil: publico, porque <img src> no puede mandar el token
                .requestMatchers(HttpMethod.GET, "/api/v1/usuarios/*/foto").permitAll()
                // Confirmar el correo con el codigo y pedir otro: publico (todavia no puede iniciar sesion).
                // Tienen limite por IP (LimiteIpFilter)
                .requestMatchers(HttpMethod.POST, "/api/v1/usuarios/verificar-correo",
                        "/api/v1/usuarios/verificar-correo/reenviar").permitAll()
                // Marcar el correo como verificado: ADMINISTRADOR o ms-autenticacion (al cambiar la temporal)
                .requestMatchers(HttpMethod.PATCH, "/api/v1/usuarios/*/verificar-correo").hasAnyRole(ADMIN, INTERNO)
                // Crear: ms-autenticacion (llave interna) o ADMINISTRADOR
                .requestMatchers(HttpMethod.POST, "/api/v1/usuarios").hasAnyRole(ADMIN, INTERNO)
                // Listar todos: ADMINISTRADOR o llave interna (ms-autenticacion revisa al arrancar si ya hay un admin)
                .requestMatchers(HttpMethod.GET, "/api/v1/usuarios").hasAnyRole(ADMIN, INTERNO)
                // Cambiar estado: solo ADMINISTRADOR
                .requestMatchers(HttpMethod.PATCH, "/api/v1/usuarios/*/estado").hasRole(ADMIN)
                // Marcar SUPER ADMINISTRADOR: solo la llave interna (ms-autenticacion al arrancar)
                .requestMatchers(HttpMethod.PATCH, "/api/v1/usuarios/*/super-administrador").hasRole(INTERNO)
                // Desactivar (borrado logico): ADMINISTRADOR o llave interna (compensacion del registro)
                .requestMatchers(HttpMethod.DELETE, "/api/v1/usuarios/*").hasAnyRole(ADMIN, INTERNO)
                // GET por id, lote, numero-control, PUT y subir/quitar foto: cualquier autenticado
                // (en el PUT y en la foto, el service revisa que sea el dueno o ADMINISTRADOR)
                .anyRequest().authenticated())
            .addFilterBefore(new ApiKeyInternaFilter(llaveInterna), UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(new JwtAuthFilter(jwtService, validarSesion ? authClient : null),
                    UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /**
     * Este servicio no tiene usuarios con password (eso es de ms-autenticacion).
     * Declararlo evita que Spring genere el "Using generated security password".
     */
    @Bean
    public UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException("ms-usuarios no autentica con usuario y password");
        };
    }

    /** 401: falta el token, expiro o es invalido. */
    private AuthenticationEntryPoint noAutenticado() {
        return (request, response, ex) -> {
            Object motivo = request.getAttribute(JwtAuthFilter.ATRIBUTO_ERROR);
            String mensaje = motivo != null ? motivo.toString() : "Falta el token de autenticacion";
            escribirError(request, response, 401, "NO_AUTENTICADO", mensaje);
        };
    }

    /**
     * 403: el token es valido pero el rol no tiene acceso. Si es un ADMINISTRADOR que entro sin el codigo del 2FA,
     * se dice que falta (DOS_PASOS_REQUERIDO), para que el front lo lleve a Mi perfil.
     */
    private AccessDeniedHandler sinPermiso() {
        return (request, response, ex) -> {
            Authentication quien = SecurityContextHolder.getContext().getAuthentication();
            if (quien != null && quien.getPrincipal() instanceof UsuarioAutenticado u && u.faltaDosPasos()) {
                escribirError(request, response, 403, "DOS_PASOS_REQUERIDO", DosPasosObligatorio.MENSAJE);
                return;
            }
            escribirError(request, response, 403, "SIN_PERMISO", "Tu rol no tiene acceso a esta accion");
        };
    }

    private static void escribirError(HttpServletRequest request, HttpServletResponse response,
            int status, String error, String mensaje) throws IOException {
        ErrorResponseDTO cuerpo = new ErrorResponseDTO(status, error, mensaje, request.getRequestURI(), null);
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(cuerpo.toJson());
    }
}
