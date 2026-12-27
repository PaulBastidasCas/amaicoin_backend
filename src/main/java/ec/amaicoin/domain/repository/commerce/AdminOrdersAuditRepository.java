package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.commerce.AdminOrdersAuditView;
import java.util.UUID;

public interface AdminOrdersAuditRepository extends ReadOnlyRepository<AdminOrdersAuditView, UUID> {
}
