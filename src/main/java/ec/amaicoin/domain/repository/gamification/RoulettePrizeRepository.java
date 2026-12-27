package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.entity.gamification.RoulettePrize;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.UUID;

public interface RoulettePrizeRepository
        extends ReadOnlyRepository<RoulettePrize, UUID>, SavingRepository<RoulettePrize> {
}
