package ec.amaicoin.security.audit.infrastructure;

import ec.amaicoin.domain.enums.AuditCategory;
import java.time.LocalDate;
import java.util.UUID;

/** Qué registros ver; lo que falte no filtra. Los dos días cuentan. {@code subjectId} es la cuenta afectada. */
public record AuditFilter(LocalDate from, LocalDate to, AuditCategory category, String table, UUID actorId,
        UUID subjectId) {
}
