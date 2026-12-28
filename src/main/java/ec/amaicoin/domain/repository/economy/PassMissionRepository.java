package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.entity.economy.PassMission;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.List;
import java.util.UUID;

public interface PassMissionRepository extends ReadOnlyRepository<PassMission, UUID>, SavingRepository<PassMission> {

    List<PassMission> findBySeasonIdOrderByLevelAscSortOrderAscTitleAsc(UUID seasonId);

    List<PassMission> findBySeasonIdAndLevel(UUID seasonId, int level);

    void delete(PassMission passMission);
}
