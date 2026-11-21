package mx.edu.itch.usuarios.controller;

import java.time.Duration;
import java.util.List;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.edu.itch.usuarios.config.UsuarioAutenticado;
import mx.edu.itch.usuarios.dto.ReenviarCodigoRequestDTO;
import mx.edu.itch.usuarios.dto.TelefonoCodigoRequestDTO;
import mx.edu.itch.usuarios.dto.UsuarioEstadoRequestDTO;
import mx.edu.itch.usuarios.dto.VerificarCorreoRequestDTO;
import mx.edu.itch.usuarios.dto.UsuarioRequestDTO;
import mx.edu.itch.usuarios.dto.UsuarioResponseDTO;
import mx.edu.itch.usuarios.entity.EstadoUsuario;
import mx.edu.itch.usuarios.entity.TipoUsuario;
import mx.edu.itch.usuarios.service.FotoService;
import mx.edu.itch.usuarios.service.TelefonoService;
import mx.edu.itch.usuarios.service.UsuarioService;
import mx.edu.itch.usuarios.service.VerificacionCorreoService;

/**
 * Endpoints de /api/v1/usuarios (contrato, seccion 7).
 * Quien puede usar cada uno se define en SecurityConfig.
 */
@RestController
@RequestMapping("/api/v1/usuarios")
@RequiredArgsConstructor
public class UsuarioController {

    private final UsuarioService usuarioService;
    private final FotoService fotoService;
    private final VerificacionCorreoService verificacionCorreo;
    private final TelefonoService telefonoService;

    /** ms-autenticacion (llave interna) o ADMINISTRADOR. */
    @PostMapping
    public ResponseEntity<UsuarioResponseDTO> crear(@Valid @RequestBody UsuarioRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(usuarioService.crear(dto));
    }

    /** ADMINISTRADOR. Filtros opcionales: ?tipo=ESTUDIANTE&estado=ACTIVO */
    @GetMapping
    public List<UsuarioResponseDTO> listar(@RequestParam(required = false) TipoUsuario tipo,
            @RequestParam(required = false) EstadoUsuario estado) {
        return usuarioService.listar(tipo, estado);
    }

    @GetMapping("/{id}")
    public UsuarioResponseDTO buscarPorId(@PathVariable Long id) {
        return usuarioService.buscarPorId(id);
    }

    /** Para otros microservicios: /api/v1/usuarios/lote?ids=1,2,3 */
    @GetMapping("/lote")
    public List<UsuarioResponseDTO> buscarLote(@RequestParam List<Long> ids) {
        return usuarioService.buscarLote(ids);
    }

    @GetMapping("/numero-control/{numeroControl}")
    public UsuarioResponseDTO buscarPorNumeroControl(@PathVariable String numeroControl) {
        return usuarioService.buscarPorNumeroControl(numeroControl);
    }

    /** El dueno del perfil o ADMINISTRADOR (lo revisa el service). */
    @PutMapping("/{id}")
    public UsuarioResponseDTO actualizar(@PathVariable Long id, @Valid @RequestBody UsuarioRequestDTO dto,
            @AuthenticationPrincipal UsuarioAutenticado solicitante) {
        return usuarioService.actualizar(id, dto, solicitante);
    }

    /**
     * Subir o cambiar la foto de perfil (el dueno o ADMINISTRADOR). multipart/form-data con el campo "foto"
     * (JPG, PNG o WEBP, maximo 2 MB). Se guarda en la carpeta fotos.carpeta del disco.
     */
    @PutMapping(path = "/{id}/foto", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UsuarioResponseDTO subirFoto(@PathVariable Long id, @RequestParam("foto") MultipartFile foto,
            @AuthenticationPrincipal UsuarioAutenticado solicitante) {
        return fotoService.guardar(id, foto, solicitante);
    }

    /** Quitar la foto de perfil (el dueno o ADMINISTRADOR). */
    @DeleteMapping("/{id}/foto")
    public UsuarioResponseDTO quitarFoto(@PathVariable Long id, @AuthenticationPrincipal UsuarioAutenticado solicitante) {
        return fotoService.quitar(id, solicitante);
    }

    /** Ver la foto de perfil. Publico, para poder usarla directo en <img src="...">. */
    @GetMapping("/{id}/foto")
    public ResponseEntity<Resource> verFoto(@PathVariable Long id) {
        FotoService.Foto foto = fotoService.leer(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(foto.tipo()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePublic())
                .body(new FileSystemResource(foto.archivo()));
    }

    /** Publico. Confirma el correo con el codigo de 6 digitos. 204; 400 si el codigo no sirve. */
    @PostMapping("/verificar-correo")
    public ResponseEntity<Void> verificarCorreo(@Valid @RequestBody VerificarCorreoRequestDTO dto) {
        verificacionCorreo.verificar(dto.getUsuario(), dto.getCodigo());
        return ResponseEntity.noContent().build();
    }

    /** Publico. Manda otro codigo; siempre 204 (no revela si la cuenta existe). */
    @PostMapping("/verificar-correo/reenviar")
    public ResponseEntity<Void> reenviarCodigoPublico(@Valid @RequestBody ReenviarCodigoRequestDTO dto) {
        verificacionCorreo.reenviarPublico(dto.getUsuario());
        return ResponseEntity.noContent().build();
    }

    /** El dueno del perfil o ADMINISTRADOR (lo revisa el service). 204; 409 si ya esta verificado; 429. */
    @PostMapping("/{id}/verificar-correo/reenviar")
    public ResponseEntity<Void> reenviarCodigo(@PathVariable Long id,
            @AuthenticationPrincipal UsuarioAutenticado solicitante) {
        verificacionCorreo.reenviar(id, solicitante);
        return ResponseEntity.noContent().build();
    }

    // ---------- Demo de SMS (Twilio Verify, contrato seccion 7): solo el dueno del perfil ----------

    /** Twilio manda un SMS con el codigo al telefono del perfil. 202; 400 sin telefono; 429; 503 si SMS no esta activo. */
    @PostMapping("/{id}/telefono/codigo")
    public ResponseEntity<Void> pedirCodigoTelefono(@PathVariable Long id,
            @AuthenticationPrincipal UsuarioAutenticado solicitante) {
        telefonoService.enviarCodigo(id, solicitante);
        return ResponseEntity.accepted().build();
    }

    /** Con el codigo correcto el telefono queda verificado. 200; 400 si no coincide o vencio. */
    @PostMapping("/{id}/telefono/verificar")
    public UsuarioResponseDTO verificarTelefono(@PathVariable Long id, @Valid @RequestBody TelefonoCodigoRequestDTO dto,
            @AuthenticationPrincipal UsuarioAutenticado solicitante) {
        return telefonoService.verificar(id, dto.getCodigo(), solicitante);
    }

    /** ADMINISTRADOR o llave interna: marca el correo como verificado. */
    @PatchMapping("/{id}/verificar-correo")
    public UsuarioResponseDTO marcarCorreoVerificado(@PathVariable Long id) {
        return verificacionCorreo.marcarVerificado(id);
    }

    /** ADMINISTRADOR. Cuerpo: { "estado": "INACTIVO" } */
    @PatchMapping("/{id}/estado")
    public UsuarioResponseDTO cambiarEstado(@PathVariable Long id, @Valid @RequestBody UsuarioEstadoRequestDTO dto) {
        return usuarioService.cambiarEstado(id, dto.getEstado());
    }

    /**
     * ADMINISTRADOR o llave interna (compensacion del registro). Borrado logico:
     * el usuario pasa a INACTIVO (0) y no se borra la fila.
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Long id,
            @AuthenticationPrincipal UsuarioAutenticado solicitante) {
        usuarioService.desactivar(id, solicitante);
        return ResponseEntity.noContent().build();
    }
}
