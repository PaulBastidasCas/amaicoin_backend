package ec.amaicoin.security.admin.application;

import ec.amaicoin.domain.entity.security.AppUser;
import ec.amaicoin.domain.enums.UserRole;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Una cuenta como la ve el administrador. {@code blocked}: no puede pedir, por dejar pedidos sin retirar.
 * {@code emailVerified}: ya demostró que ese correo es suyo. {@code deletedAt} viene solo si se borraron sus datos.
 */
public record UserDetail(UUID id, String email, UserRole role, String fullName, String displayName, String cedula,
        boolean active, boolean emailVerified, boolean googleLinked, boolean blocked, OffsetDateTime blockedAt,
        String blockedReason, int abandonedOrders, OffsetDateTime cashSuspendedUntil,
        OffsetDateTime deunaSuspendedUntil, OffsetDateTime gamesPausedUntil, OffsetDateTime createdAt,
        OffsetDateTime lastLoginAt, OffsetDateTime deletedAt) {

    static UserDetail of(AppUser u) {
        return new UserDetail(u.getId(), u.getEmail(), u.getRole(), u.getFullName(), u.getDisplayName(), u.getCedula(),
                u.isActive(), u.getEmailVerifiedAt() != null, u.getGoogleSub() != null, u.isBlocked(), u.getBlockedAt(),
                u.getBlockedReason(), u.getAbandonedOrdersCount(), u.getCashSuspendedUntil(),
                u.getDeunaSuspendedUntil(), u.getGamificationPausedUntil(), u.getCreatedAt(), u.getLastLoginAt(),
                u.getAnonymizedAt());
    }
}
