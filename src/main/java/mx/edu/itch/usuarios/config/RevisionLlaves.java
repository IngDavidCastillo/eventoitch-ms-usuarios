package mx.edu.itch.usuarios.config;

import java.util.List;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;

/**
 * Al arrancar revisa que las llaves no sean debiles (contrato, seccion 5). Si alguna lo es, el micro NO arranca
 * y el log dice cual y por que. Nunca imprime el valor de la llave.
 *
 * JWT_SECRET: 32 caracteres o mas, al menos 12 caracteres distintos y que no sea un texto de ejemplo.
 * INTERNAL_API_KEY: 16 caracteres o mas, al menos 8 distintos, que no sea de ejemplo y distinta de JWT_SECRET.
 */
@Component
public class RevisionLlaves {

    /** Textos de ejemplo (README, tutoriales) que nunca deben usarse como llave real. */
    static final List<String> DE_EJEMPLO = List.of("una-llave", "la_misma_llave", "cambia", "changeme", "secret",
            "password", "ejemplo", "example", "1234567890", "abcdefgh", "qwerty");

    @Value("${jwt.secret:}")
    private String jwtSecret;

    @Value("${internal.api-key:}")
    private String llaveInterna;

    @PostConstruct
    void revisar() {
        revisarJwt(jwtSecret);
        revisarLlaveInterna(llaveInterna, jwtSecret);
    }

    static void revisarJwt(String llave) {
        revisar("JWT_SECRET", llave, 32, 12);
    }

    static void revisarLlaveInterna(String llave, String jwt) {
        revisar("INTERNAL_API_KEY", llave, 16, 8);
        if (llave.equals(jwt)) {
            throw new IllegalStateException("INTERNAL_API_KEY no puede ser igual a JWT_SECRET: usa dos llaves distintas");
        }
    }

    private static void revisar(String nombre, String llave, int minimo, int distintos) {
        if (llave == null || llave.isBlank()) {
            throw new IllegalStateException("Falta la variable de entorno " + nombre);
        }
        if (llave.length() < minimo) {
            throw new IllegalStateException(nombre + " es muy corta: debe tener al menos " + minimo + " caracteres");
        }
        if (llave.chars().distinct().count() < distintos) {
            throw new IllegalStateException(nombre + " es muy facil de adivinar: usa al menos " + distintos
                    + " caracteres distintos (mezcla letras, numeros y simbolos)");
        }
        String minusculas = llave.toLowerCase(Locale.ROOT);
        for (String ejemplo : DE_EJEMPLO) {
            if (minusculas.contains(ejemplo)) {
                throw new IllegalStateException(nombre + " parece un texto de ejemplo (contiene \"" + ejemplo
                        + "\"): genera una llave al azar");
            }
        }
    }
}
