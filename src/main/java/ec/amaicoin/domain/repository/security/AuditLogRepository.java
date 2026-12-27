package ec.amaicoin.domain.repository.security;

import ec.amaicoin.domain.entity.security.AuditLogEntry;
import ec.amaicoin.domain.repository.ReadOnlyRepository;

public interface AuditLogRepository extends ReadOnlyRepository<AuditLogEntry, Long> {
}
