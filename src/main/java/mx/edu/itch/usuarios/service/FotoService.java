package mx.edu.itch.usuarios.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import mx.edu.itch.usuarios.config.UsuarioAutenticado;
import mx.edu.itch.usuarios.dto.UsuarioResponseDTO;
import mx.edu.itch.usuarios.entity.Usuario;
import mx.edu.itch.usuarios.exception.RecursoNoEncontradoException;
import mx.edu.itch.usuarios.exception.SinPermisoException;
import mx.edu.itch.usuarios.exception.ValidacionException;
import mx.edu.itch.usuarios.mapper.UsuarioMapper;
import mx.edu.itch.usuarios.repository.UsuarioRepository;

/**
 * Fotos de perfil. El archivo se guarda en una carpeta del disco (fotos.carpeta, por defecto
 * C:/EventoITCH/fotos) con el nombre {id}.jpg / .png / .webp, y en la base solo queda la ruta
 * para verla: /api/v1/usuarios/{id}/foto (en fotografia_url).
 */
@Service
public class FotoService {

    private static final Logger log = LoggerFactory.getLogger(FotoService.class);

    /** Tipos permitidos y su extension. */
    private static final Map<String, String> TIPOS = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp");

    private static final long MAXIMO_BYTES = 2L * 1024 * 1024; // 2 MB

    private final UsuarioRepository usuarioRepository;
    private final UsuarioMapper usuarioMapper;
    private final Path carpeta;

    public FotoService(UsuarioRepository usuarioRepository, UsuarioMapper usuarioMapper,
            @Value("${fotos.carpeta}") String carpeta) {
        this.usuarioRepository = usuarioRepository;
        this.usuarioMapper = usuarioMapper;
        this.carpeta = Path.of(carpeta).toAbsolutePath().normalize();
    }

    /** La foto que se va a mostrar: el archivo y su tipo (image/jpeg...). */
    public record Foto(Path archivo, String tipo) {}

    /** PUT /api/v1/usuarios/{id}/foto: solo el dueno del perfil o un ADMINISTRADOR. */
    @Transactional
    public UsuarioResponseDTO guardar(Long id, MultipartFile archivo, UsuarioAutenticado solicitante) {
        revisarPermiso(id, solicitante);
        Usuario usuario = obtener(id);

        if (archivo == null || archivo.isEmpty()) {
            throw new ValidacionException("Selecciona una imagen");
        }
        if (archivo.getSize() > MAXIMO_BYTES) {
            throw new ValidacionException("La foto pesa mas de 2 MB");
        }
        String tipo = tipoReal(archivo);
        if (tipo == null) {
            throw new ValidacionException("La foto debe ser JPG, PNG o WEBP");
        }

        try {
            Files.createDirectories(carpeta);
            borrarArchivos(id);
            Path destino = carpeta.resolve(id + "." + TIPOS.get(tipo));
            try (InputStream entrada = archivo.getInputStream()) {
                Files.copy(entrada, destino, StandardCopyOption.REPLACE_EXISTING);
            }
            log.info("Foto del usuario {} guardada en {}", id, destino);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo guardar la foto en " + carpeta, e);
        }

        // ?v= cambia en cada foto nueva para que el navegador no muestre la vieja guardada en cache
        usuario.setFotografiaUrl("/api/v1/usuarios/" + id + "/foto?v=" + System.currentTimeMillis());
        return usuarioMapper.toResponse(usuarioRepository.save(usuario));
    }

    /** DELETE /api/v1/usuarios/{id}/foto: borra el archivo y deja fotografia_url vacio. */
    @Transactional
    public UsuarioResponseDTO quitar(Long id, UsuarioAutenticado solicitante) {
        revisarPermiso(id, solicitante);
        Usuario usuario = obtener(id);
        try {
            borrarArchivos(id);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo borrar la foto de " + carpeta, e);
        }
        usuario.setFotografiaUrl(null);
        return usuarioMapper.toResponse(usuarioRepository.save(usuario));
    }

    /** GET /api/v1/usuarios/{id}/foto (publico, para poder usarla en <img src>). */
    public Foto leer(Long id) {
        return TIPOS.entrySet().stream()
                .map(t -> new Foto(carpeta.resolve(id + "." + t.getValue()), t.getKey()))
                .filter(f -> Files.isRegularFile(f.archivo()))
                .findFirst()
                .orElseThrow(() -> new RecursoNoEncontradoException("El usuario " + id + " no tiene foto"));
    }

    private void revisarPermiso(Long id, UsuarioAutenticado solicitante) {
        if (!id.equals(solicitante.usuarioId()) && !solicitante.actuaComoAdministrador()) {
            throw new SinPermisoException("Solo puedes cambiar tu propia foto");
        }
    }

    private Usuario obtener(Long id) {
        return usuarioRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("No existe un usuario con id " + id));
    }

    private void borrarArchivos(Long id) throws IOException {
        for (String extension : TIPOS.values()) {
            Files.deleteIfExists(carpeta.resolve(id + "." + extension));
        }
    }

    /**
     * Revisa los primeros bytes del archivo (no basta con la extension ni el Content-Type,
     * que los manda el navegador). Devuelve el tipo real o null si no es JPG, PNG ni WEBP.
     */
    private static String tipoReal(MultipartFile archivo) {
        byte[] b = new byte[12];
        int leidos;
        try (InputStream entrada = archivo.getInputStream()) {
            leidos = entrada.readNBytes(b, 0, b.length);
        } catch (IOException e) {
            return null;
        }
        if (leidos >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (leidos >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "image/png";
        }
        if (leidos >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        return null;
    }
}
