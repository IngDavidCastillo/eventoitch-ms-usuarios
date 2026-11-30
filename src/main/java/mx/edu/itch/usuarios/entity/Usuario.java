package mx.edu.itch.usuarios.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Perfil de una persona del sistema (tabla "usuarios" en db_usuarios).
 * Solo se usa dentro del servicio: hacia afuera siempre se devuelven DTOs.
 */
@Entity
@Table(name = "usuarios")
@Getter
@Setter
@NoArgsConstructor
public class Usuario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "nombre", nullable = false, length = 80)
    private String nombre;

    @Column(name = "apellidos", nullable = false, length = 120)
    private String apellidos;

    @Column(name = "numero_control", unique = true, length = 20)
    private String numeroControl;

    @Column(name = "rfc", unique = true, length = 13)
    private String rfc;

    @Column(name = "email", nullable = false, unique = true, length = 120)
    private String email;

    @Column(name = "telefono", length = 15)
    private String telefono;

    @Column(name = "fotografia_url", length = 500)
    private String fotografiaUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_usuario", nullable = false, length = 20)
    private TipoUsuario tipoUsuario;

    /** 1 = ACTIVO, 0 = INACTIVO (borrado logico). */
    @Convert(converter = EstadoUsuarioConverter.class)
    @Column(name = "estado", nullable = false, columnDefinition = "TINYINT DEFAULT 1")
    private EstadoUsuario estado = EstadoUsuario.ACTIVO;

    /**
     * SUPER ADMINISTRADOR: el ADMINISTRADOR que se crea al arrancar (como el root de MySQL). Ningun otro
     * administrador lo puede editar, desactivar, cambiar de rol ni tocarle la contrasena o el 2FA, y solo el
     * puede crear o quitar administradores. Solo lo pone ms-autenticacion con la llave interna al arrancar.
     * Las filas que ya existian quedan en 0.
     */
    @Column(name = "super_administrador", nullable = false, columnDefinition = "BIT(1) NOT NULL DEFAULT 0")
    private boolean superAdministrador = false;

    @Column(name = "fecha_creacion", nullable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    @Column(name = "fecha_actualizacion")
    private LocalDateTime fechaActualizacion;

    /**
     * Si ya confirmo su correo con el codigo de 6 digitos. Las filas que ya existian antes de esta columna
     * quedan en 1 (DEFAULT 1); las cuentas nuevas del registro publico se guardan en 0.
     */
    @Column(name = "email_verificado", nullable = false, columnDefinition = "BIT(1) NOT NULL DEFAULT 1")
    private boolean emailVerificado = true;

    /** Codigo de verificacion del correo, cifrado con BCrypt (nunca el codigo tal cual). */
    @Column(name = "verificacion_hash", length = 100)
    private String verificacionHash;

    @Column(name = "verificacion_expira")
    private LocalDateTime verificacionExpira;

    /** Codigos equivocados con el codigo actual; al llegar a 5 hay que pedir otro. */
    @Column(name = "verificacion_intentos", nullable = false, columnDefinition = "INT NOT NULL DEFAULT 0")
    private int verificacionIntentos;

    /** Cuando se mando el ultimo codigo (para no mandar mas de 1 cada 60 s). */
    @Column(name = "verificacion_enviada")
    private LocalDateTime verificacionEnviada;

    /** Se ejecuta solo antes del primer INSERT. */
    @PrePersist
    void alCrear() {
        fechaCreacion = LocalDateTime.now();
        if (estado == null) {
            estado = EstadoUsuario.ACTIVO;
        }
    }

    /** Se ejecuta antes de cada UPDATE. */
    @PreUpdate
    void alActualizar() {
        fechaActualizacion = LocalDateTime.now();
    }
}
