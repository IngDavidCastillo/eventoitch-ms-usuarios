package mx.edu.itch.usuarios.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import mx.edu.itch.usuarios.entity.EstadoUsuario;
import mx.edu.itch.usuarios.entity.TipoUsuario;
import mx.edu.itch.usuarios.entity.Usuario;

/**
 * Acceso a la tabla "usuarios". Spring Data genera el SQL a partir del nombre de cada metodo.
 * Ya hereda de JpaRepository: save, findById, findAll, findAllById (para /lote), deleteById, etc.
 */
@Repository
public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

    // Para GET /usuarios/numero-control/{numeroControl}
    Optional<Usuario> findByNumeroControl(String numeroControl);

    // Para reactivar a un usuario INACTIVO que se vuelve a registrar
    Optional<Usuario> findByEmail(String email);

    Optional<Usuario> findByRfc(String rfc);

    // Para validar duplicados antes de guardar (409 CONFLICTO)
    boolean existsByEmail(String email);

    boolean existsByNumeroControl(String numeroControl);

    boolean existsByRfc(String rfc);

    // Para validar duplicados al actualizar, sin chocar con el mismo usuario
    boolean existsByEmailAndIdNot(String email, Long id);

    boolean existsByNumeroControlAndIdNot(String numeroControl, Long id);

    boolean existsByRfcAndIdNot(String rfc, Long id);

    // Filtros de GET /usuarios?tipo=&estado=
    List<Usuario> findByTipoUsuario(TipoUsuario tipoUsuario);

    List<Usuario> findByEstado(EstadoUsuario estado);

    List<Usuario> findByTipoUsuarioAndEstado(TipoUsuario tipoUsuario, EstadoUsuario estado);

    // Para no dejar el sistema sin ningun ADMINISTRADOR activo
    long countByTipoUsuarioAndEstado(TipoUsuario tipoUsuario, EstadoUsuario estado);

    /** Cuantos SUPER ADMINISTRADOR activos hay (para no quedarse sin ninguno). */
    long countByEstadoAndSuperAdministradorTrue(EstadoUsuario estado);
}
