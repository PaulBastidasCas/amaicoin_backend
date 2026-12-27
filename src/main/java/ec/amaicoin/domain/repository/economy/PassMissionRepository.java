package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.entity.economy.PassMission;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.UUID;

public interface PassMissionRepository extends ReadOnlyRepository<PassMission, UUID>, SavingRepository<PassMission> {

    void delete(PassMission passMission);
}
