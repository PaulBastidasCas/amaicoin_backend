package ec.amaicoin.commerce.shift.infrastructure;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Un vendedor asignado a un carrito. */
public record StaffMember(UUID userId, String fullName, String email, OffsetDateTime assignedAt) {
}
