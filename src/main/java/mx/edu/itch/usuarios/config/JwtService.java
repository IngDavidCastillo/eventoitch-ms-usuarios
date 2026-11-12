package mx.edu.itch.usuarios.config;

import java.nio.charset.StandardCharsets;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.Keys;

/**
 * Valida los JWT que emite ms-autenticacion (HS256, misma llave JWT_SECRET en todo el equipo).
 * Este servicio solo valida tokens; no los crea.
 */
@Component
public class JwtService {

    private final SecretKey llave;

    public JwtService(@Value("${jwt.secret}") String secreto) {
        if (secreto == null || secreto.length() < 32) {
            throw new IllegalStateException("JWT_SECRET debe tener al menos 32 caracteres");
        }
        this.llave = Keys.hmacShaKeyFor(secreto.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Revisa firma y expiracion, y saca los claims del contrato (sub, usuarioId, rol).
     *
     * @throws JwtException si el token es invalido o ya expiro
     */
    public UsuarioAutenticado validar(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(llave)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String username = claims.getSubject();
        Number usuarioId = claims.get("usuarioId", Number.class);
        String rol = claims.get("rol", String.class);

        if (username == null || usuarioId == null || rol == null) {
            throw new MalformedJwtException("Al token le faltan claims (sub, usuarioId o rol)");
        }
        return new UsuarioAutenticado(usuarioId.longValue(), username, rol);
    }
}
