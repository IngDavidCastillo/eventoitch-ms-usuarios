package mx.edu.itch.usuarios.config;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** El micro no arranca con llaves debiles (contrato, seccion 5). */
class RevisionLlavesTest {

    static final String BUENA = "kQ8#vZ2!mR7@tL4$wX9^pN3&hB6*cJ1%";

    @Test
    void jwtBuenoArranca() {
        RevisionLlaves.revisarJwt(BUENA);
    }

    @Test
    void jwtVacioNoArranca() {
        assertThatThrownBy(() -> RevisionLlaves.revisarJwt("")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Falta la variable de entorno JWT_SECRET");
    }

    @Test
    void jwtCortoNoArranca() {
        assertThatThrownBy(() -> RevisionLlaves.revisarJwt("kQ8#vZ2!mR7@tL4$"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("al menos 32");
    }

    @Test
    void jwtRepetitivoNoArranca() {
        assertThatThrownBy(() -> RevisionLlaves.revisarJwt("abababababababababababababababab12"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("facil de adivinar");
    }

    @Test
    void jwtDelReadmeNoArranca() {
        assertThatThrownBy(() -> RevisionLlaves.revisarJwt("una-llave-de-al-menos-32-caracteres"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("ejemplo");
    }

    @Test
    void llaveInternaIgualAlJwtNoArranca() {
        assertThatThrownBy(() -> RevisionLlaves.revisarLlaveInterna(BUENA, BUENA))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("igual a JWT_SECRET");
    }

    @Test
    void llaveInternaCortaNoArranca() {
        assertThatThrownBy(() -> RevisionLlaves.revisarLlaveInterna("Ab3$xY9", BUENA))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("muy corta");
    }

    @Test
    void llaveInternaBuenaArranca() {
        RevisionLlaves.revisarLlaveInterna("Interna#2026-kQz8", BUENA);
    }
}
