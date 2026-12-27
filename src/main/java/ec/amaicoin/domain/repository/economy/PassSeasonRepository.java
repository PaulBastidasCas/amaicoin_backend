package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.entity.economy.PassSeason;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.UUID;

public interface PassSeasonRepository extends ReadOnlyRepository<PassSeason, UUID>, SavingRepository<PassSeason> {

    void delete(PassSeason passSeason);
}
