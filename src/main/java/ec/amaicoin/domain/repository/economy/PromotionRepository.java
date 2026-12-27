package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.entity.economy.Promotion;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.UUID;

public interface PromotionRepository extends ReadOnlyRepository<Promotion, UUID>, SavingRepository<Promotion> {
}
