package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.entity.economy.PassLevel;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.UUID;

public interface PassLevelRepository extends ReadOnlyRepository<PassLevel, UUID>, SavingRepository<PassLevel> {

    void delete(PassLevel passLevel);
}
