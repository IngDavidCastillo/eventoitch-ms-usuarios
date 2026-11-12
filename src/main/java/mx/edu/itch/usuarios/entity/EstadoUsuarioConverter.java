package mx.edu.itch.usuarios.entity;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Traduce EstadoUsuario a la columna numerica "estado": ACTIVO -> 1, INACTIVO -> 0.
 * JPA lo usa solo al guardar y al leer; el resto del codigo sigue trabajando con el enum.
 */
@Converter
public class EstadoUsuarioConverter implements AttributeConverter<EstadoUsuario, Integer> {

    @Override
    public Integer convertToDatabaseColumn(EstadoUsuario estado) {
        return estado == null ? null : estado.getValor();
    }

    @Override
    public EstadoUsuario convertToEntityAttribute(Integer valor) {
        return valor == null ? null : EstadoUsuario.desdeValor(valor);
    }
}
