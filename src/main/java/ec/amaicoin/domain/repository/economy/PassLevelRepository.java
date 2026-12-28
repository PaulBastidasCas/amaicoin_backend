package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.entity.economy.PassLevel;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PassLevelRepository extends ReadOnlyRepository<PassLevel, UUID>, SavingRepository<PassLevel> {

    List<PassLevel> findBySeasonIdOrderByLevel(UUID seasonId);

    Optional<PassLevel> findBySeasonIdAndLevel(UUID seasonId, int level);

    void delete(PassLevel passLevel);

    /** Envía ya lo pendiente a la base. */
    void flush();
}
