package ec.amaicoin.security.admin.infrastructure;

import ec.amaicoin.domain.enums.UserRole;
import jakarta.validation.constraints.Size;

/**
 * Qué cuentas buscar; lo que falte no filtra. {@code text} busca en el nombre, el alias y el correo, o una cédula completa.
 */
public record UserFilter(@Size(max = 100) String text, UserRole role, Boolean active, Boolean blocked) {
}
