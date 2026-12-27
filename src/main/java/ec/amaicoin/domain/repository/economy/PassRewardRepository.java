package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.entity.economy.PassReward;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.UUID;

public interface PassRewardRepository extends ReadOnlyRepository<PassReward, UUID>, SavingRepository<PassReward> {

    void delete(PassReward passReward);
}
