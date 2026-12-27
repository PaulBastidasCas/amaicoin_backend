package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.entity.economy.UserPassReward;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;

public interface UserPassRewardRepository extends ReadOnlyRepository<UserPassReward, UUID> {
}
