package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.entity.commerce.StockCount;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;

public interface StockCountRepository extends ReadOnlyRepository<StockCount, UUID> {
}
