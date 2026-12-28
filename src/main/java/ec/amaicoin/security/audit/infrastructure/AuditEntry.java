package ec.amaicoin.security.audit.infrastructure;

import com.fasterxml.jackson.annotation.JsonRawValue;
import ec.amaicoin.domain.enums.AuditCategory;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Un registro de la bitácora. Sin {@code actorId} lo hizo el sistema. {@code changes} trae, por cada columna, el valor
 * anterior y el nuevo; de un dato personal solo dice que cambió.
 */
public record AuditEntry(long id, OffsetDateTime createdAt, AuditCategory category, String action, UUID actorId,
        String actorName, UUID subjectId, String subjectName, String tableName, String rowKey,
        @JsonRawValue String changes, @JsonRawValue String detail) {
}
