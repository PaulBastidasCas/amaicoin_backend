package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.commerce.AdminUnclaimedOrdersView;
import java.util.UUID;

public interface AdminUnclaimedOrdersRepository extends ReadOnlyRepository<AdminUnclaimedOrdersView, UUID> {
}
