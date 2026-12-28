package ec.amaicoin.security.admin.infrastructure;

import ec.amaicoin.domain.enums.UserRole;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Un vendedor o un administrador, con los carritos en que atiende. */
public record StaffAccount(UUID id, String fullName, String email, UserRole role, boolean active,
        OffsetDateTime lastLoginAt, List<String> carts) {
}
