package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.commerce.AdminPendingVerificationsView;
import java.util.UUID;

public interface AdminPendingVerificationsRepository extends ReadOnlyRepository<AdminPendingVerificationsView, UUID> {
}
