package mx.edu.itch.usuarios.entity;

/**
 * ACTIVO: puede usar el sistema. INACTIVO: fue dado de baja (borrado logico, no se borra la fila).
 * En la base se guarda como numero (1 = ACTIVO, 0 = INACTIVO), como pide el proyecto integrador.
 * En el JSON de la API se sigue viendo como texto: "ACTIVO" o "INACTIVO".
 */
public enum EstadoUsuario {
    ACTIVO(1),
    INACTIVO(0);

    private final int valor;

    EstadoUsuario(int valor) {
        this.valor = valor;
    }

    public int getValor() {
        return valor;
    }

    public static EstadoUsuario desdeValor(int valor) {
        return valor == 1 ? ACTIVO : INACTIVO;
    }
}
