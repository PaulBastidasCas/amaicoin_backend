package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.entity.economy.PromotionProduct;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.Optional;
import java.util.UUID;

public interface PromotionProductRepository
        extends ReadOnlyRepository<PromotionProduct, UUID>, SavingRepository<PromotionProduct> {

    Optional<PromotionProduct> findByPromotionIdAndProductId(UUID promotionId, UUID productId);
}
