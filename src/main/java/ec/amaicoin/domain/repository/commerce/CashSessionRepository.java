package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.entity.commerce.CashSession;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;

public interface CashSessionRepository extends ReadOnlyRepository<CashSession, UUID> {
}
