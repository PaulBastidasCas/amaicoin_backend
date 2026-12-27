package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.entity.gamification.UserReward;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;

public interface UserRewardRepository extends ReadOnlyRepository<UserReward, UUID> {
}
