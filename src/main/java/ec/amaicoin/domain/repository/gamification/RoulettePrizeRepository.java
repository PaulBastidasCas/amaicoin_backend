package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.entity.gamification.RoulettePrize;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface RoulettePrizeRepository
        extends ReadOnlyRepository<RoulettePrize, UUID>, SavingRepository<RoulettePrize> {

    Slice<RoulettePrize> findAllByOrderByWeightDesc(Pageable page);
}
