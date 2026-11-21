package mx.edu.itch.usuarios.config;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Roles que deben tener la verificacion en dos pasos (DOS_PASOS_OBLIGATORIO, por defecto ADMINISTRADOR y
 * ORGANIZADOR; vacio lo apaga). Contrato, secciones 5 y 8.
 *
 * Una sesion de esos roles sin dosPasos=true en el token puede usar lo basico (ver y editar su propio perfil),
 * pero no lo que solo un ADMINISTRADOR puede hacer: ahi responde 403 DOS_PASOS_REQUERIDO.
 */
@Component
public class DosPasosObligatorio {

    public static final String MENSAJE =
            "Activa la verificacion en dos pasos en Mi perfil para usar esta seccion";

    private final Set<String> roles;

    public DosPasosObligatorio(@Value("${dos-pasos.obligatorio:ADMINISTRADOR,ORGANIZADOR}") String roles) {
        this.roles = Arrays.stream(roles.split(","))
                .map(String::trim)
                .filter(r -> !r.isEmpty())
                .map(String::toUpperCase)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** true si ese rol debe tener el 2FA activo. */
    public boolean aplica(String rol) {
        return rol != null && roles.contains(rol);
    }

    /** true si a esta sesion le falta el 2FA para lo que solo su rol puede hacer. */
    public boolean pendiente(String rol, boolean dosPasos) {
        return aplica(rol) && !dosPasos;
    }
}
