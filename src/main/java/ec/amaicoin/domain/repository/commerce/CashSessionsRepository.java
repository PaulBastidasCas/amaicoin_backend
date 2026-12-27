package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.commerce.CashSessionsView;
import java.util.UUID;

public interface CashSessionsRepository extends ReadOnlyRepository<CashSessionsView, UUID> {
}
