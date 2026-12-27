package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.entity.gamification.RankingResult;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;

public interface RankingResultRepository extends ReadOnlyRepository<RankingResult, UUID> {
}
