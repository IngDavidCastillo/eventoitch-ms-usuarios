package mx.edu.itch.usuarios.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import mx.edu.itch.usuarios.client.AuthClient;

/** ms-usuarios pregunta a ms-autenticacion si la sesion sigue activa (contrato, seccion 8). */
class JwtAuthFilterTest {

    static final String BEARER = "Bearer token-de-prueba";

    final JwtService jwtService = mock(JwtService.class);
    final AuthClient authClient = mock(AuthClient.class);

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletRequest peticion(String metodo, String ruta) {
        MockHttpServletRequest req = new MockHttpServletRequest(metodo, ruta);
        req.addHeader("Authorization", BEARER);
        return req;
    }

    @Test
    void sesionActivaQuedaAutenticado() throws Exception {
        when(jwtService.validar("token-de-prueba")).thenReturn(new UsuarioAutenticado(15L, "20520123", "ESTUDIANTE"));
        when(authClient.revisarSesion(BEARER)).thenReturn(null);

        new JwtAuthFilter(jwtService, authClient).doFilter(peticion("GET", "/api/v1/usuarios/15"),
                new MockHttpServletResponse(), new MockFilterChain());

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
    }

    @Test
    void sesionCerradaNoAutenticaYGuardaElMotivo() throws Exception {
        when(jwtService.validar("token-de-prueba")).thenReturn(new UsuarioAutenticado(15L, "20520123", "ESTUDIANTE"));
        when(authClient.revisarSesion(BEARER)).thenReturn("La sesion ya fue cerrada, inicia sesion de nuevo");
        MockHttpServletRequest req = peticion("GET", "/api/v1/usuarios/15");

        new JwtAuthFilter(jwtService, authClient).doFilter(req, new MockHttpServletResponse(), new MockFilterChain());

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(req.getAttribute(JwtAuthFilter.ATRIBUTO_ERROR)).isEqualTo("La sesion ya fue cerrada, inicia sesion de nuevo");
    }

    @Test
    void conValidacionApagadaSoloRevisaLaFirma() throws Exception {
        when(jwtService.validar("token-de-prueba")).thenReturn(new UsuarioAutenticado(15L, "20520123", "ESTUDIANTE"));

        new JwtAuthFilter(jwtService, null).doFilter(peticion("GET", "/api/v1/usuarios/15"),
                new MockHttpServletResponse(), new MockFilterChain());

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
    }

    @Test
    void laFotoPublicaNoPreguntaPorLaSesion() throws Exception {
        new JwtAuthFilter(jwtService, authClient).doFilter(peticion("GET", "/api/v1/usuarios/15/foto"),
                new MockHttpServletResponse(), new MockFilterChain());

        verify(authClient, never()).revisarSesion(anyString());
    }
    // ---------- Verificacion en dos pasos (contrato, seccion 8) ----------

    @Test
    void unAdministradorSinDosPasosNoRecibeSuRol() throws Exception {
        when(jwtService.validar("token-de-prueba"))
                .thenReturn(new UsuarioAutenticado(5L, "ADMIN", "ADMINISTRADOR", true));

        new JwtAuthFilter(jwtService, null).doFilter(peticion("GET", "/api/v1/usuarios"),
                new MockHttpServletResponse(), new MockFilterChain());

        assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
                .extracting(Object::toString).containsExactly("ROLE_ADMINISTRADOR_SIN_DOS_PASOS");
    }

    @Test
    void unAdministradorConDosPasosRecibeSuRol() throws Exception {
        when(jwtService.validar("token-de-prueba")).thenReturn(new UsuarioAutenticado(5L, "ADMIN", "ADMINISTRADOR"));

        new JwtAuthFilter(jwtService, null).doFilter(peticion("GET", "/api/v1/usuarios"),
                new MockHttpServletResponse(), new MockFilterChain());

        assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
                .extracting(Object::toString).containsExactly("ROLE_ADMINISTRADOR");
    }
}
