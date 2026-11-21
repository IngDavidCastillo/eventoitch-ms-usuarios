package mx.edu.itch.usuarios.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import org.junit.jupiter.api.Test;

import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

/** El claim dosPasos del token (contrato, seccion 5): sin el, un ADMINISTRADOR queda con el 2FA pendiente. */
class JwtServiceTest {

    static final String LLAVE = "pRueba-Kx7mQ2pR9taB-llave-de-pruebas-larga";

    final JwtService jwtService = new JwtService(LLAVE, new DosPasosObligatorio("ADMINISTRADOR,ORGANIZADOR"));

    private JwtBuilder token(String rol) {
        return Jwts.builder()
                .subject("ADMIN")
                .claim("usuarioId", 5)
                .claim("rol", rol)
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(LLAVE.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void unAdministradorConDosPasosNoTienePendientes() {
        UsuarioAutenticado u = jwtService.validar(token("ADMINISTRADOR").claim("dosPasos", true).compact());

        assertThat(u.faltaDosPasos()).isFalse();
    }

    @Test
    void unAdministradorSinElClaimQuedaPendiente() {
        assertThat(jwtService.validar(token("ADMINISTRADOR").compact()).faltaDosPasos()).isTrue();
        assertThat(jwtService.validar(token("ADMINISTRADOR").claim("dosPasos", false).compact()).faltaDosPasos())
                .isTrue();
    }

    @Test
    void unEstudianteNoLoNecesita() {
        assertThat(jwtService.validar(token("ESTUDIANTE").compact()).faltaDosPasos()).isFalse();
    }
}
