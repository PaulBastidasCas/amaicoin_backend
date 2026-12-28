package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.entity.economy.PassReward;
import ec.amaicoin.domain.enums.PassTrack;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PassRewardRepository extends ReadOnlyRepository<PassReward, UUID>, SavingRepository<PassReward> {

    List<PassReward> findBySeasonId(UUID seasonId);

    Optional<PassReward> findBySeasonIdAndLevelAndTrack(UUID seasonId, int level, PassTrack track);

    void delete(PassReward passReward);
}
