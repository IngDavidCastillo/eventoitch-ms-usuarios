package mx.edu.itch.usuarios.mapper;

import org.springframework.stereotype.Component;

import mx.edu.itch.usuarios.dto.UsuarioRequestDTO;
import mx.edu.itch.usuarios.dto.UsuarioResponseDTO;
import mx.edu.itch.usuarios.entity.Usuario;

/**
 * Convierte entre la entidad Usuario y sus DTOs.
 * Tambien limpia los datos: quita espacios, email en minusculas, RFC en mayusculas
 * y convierte textos vacios en null (para no chocar con UNIQUE).
 */
@Component
public class UsuarioMapper {

    public Usuario toEntity(UsuarioRequestDTO dto) {
        Usuario usuario = new Usuario();
        copiarDatos(dto, usuario);
        return usuario;
    }

    /** Copia los datos del DTO sobre un usuario que ya existe (PUT). */
    public void copiarDatos(UsuarioRequestDTO dto, Usuario usuario) {
        usuario.setNombre(limpiar(dto.getNombre()));
        usuario.setApellidos(limpiar(dto.getApellidos()));
        usuario.setNumeroControl(limpiar(dto.getNumeroControl()));
        usuario.setRfc(mayusculas(limpiar(dto.getRfc())));
        usuario.setEmail(minusculas(limpiar(dto.getEmail())));
        usuario.setTelefono(limpiar(dto.getTelefono()));
        usuario.setFotografiaUrl(limpiar(dto.getFotografiaUrl()));
        usuario.setTipoUsuario(dto.getTipoUsuario());
    }

    public UsuarioResponseDTO toResponse(Usuario usuario) {
        UsuarioResponseDTO dto = new UsuarioResponseDTO();
        dto.setId(usuario.getId());
        dto.setNombre(usuario.getNombre());
        dto.setApellidos(usuario.getApellidos());
        dto.setNumeroControl(usuario.getNumeroControl());
        dto.setRfc(usuario.getRfc());
        dto.setEmail(usuario.getEmail());
        dto.setTelefono(usuario.getTelefono());
        dto.setFotografiaUrl(usuario.getFotografiaUrl());
        dto.setTipoUsuario(usuario.getTipoUsuario());
        dto.setEstado(usuario.getEstado());
        dto.setEmailVerificado(usuario.isEmailVerificado());
        dto.setSuperAdministrador(usuario.isSuperAdministrador());
        return dto;
    }

    private static String limpiar(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        return texto.trim();
    }

    private static String minusculas(String texto) {
        return texto == null ? null : texto.toLowerCase();
    }

    private static String mayusculas(String texto) {
        return texto == null ? null : texto.toUpperCase();
    }
}
