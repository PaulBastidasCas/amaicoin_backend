package ec.amaicoin.security.admin.infrastructure;

import ec.amaicoin.domain.enums.UserRole;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Una cuenta en los resultados de una búsqueda. */
public record UserSummary(UUID id, String fullName, String email, UserRole role, boolean active, boolean blocked,
        OffsetDateTime createdAt, OffsetDateTime lastLoginAt) {
}
