package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.entity.gamification.UserGameStats;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;

public interface UserGameStatsRepository extends ReadOnlyRepository<UserGameStats, UUID> {
}
