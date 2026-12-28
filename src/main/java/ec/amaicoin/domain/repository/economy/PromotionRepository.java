package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.entity.economy.Promotion;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface PromotionRepository extends ReadOnlyRepository<Promotion, UUID>, SavingRepository<Promotion> {

    Slice<Promotion> findAllByOrderByStartsAtDesc(Pageable page);
}
