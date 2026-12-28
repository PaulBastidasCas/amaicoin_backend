package ec.amaicoin.security.account.application;

import ec.amaicoin.domain.entity.security.AppUser;
import ec.amaicoin.domain.enums.UserRole;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Los datos de la propia cuenta. {@code displayName} es el alias de los rankings; sin él se muestra «Nombre I.». */
public record Profile(UUID id, String email, UserRole role, String fullName, String displayName, String cedula,
        boolean googleLinked, OffsetDateTime createdAt) {

    static Profile of(AppUser u) {
        return new Profile(u.getId(), u.getEmail(), u.getRole(), u.getFullName(), u.getDisplayName(), u.getCedula(),
                u.getGoogleSub() != null, u.getCreatedAt());
    }
}
