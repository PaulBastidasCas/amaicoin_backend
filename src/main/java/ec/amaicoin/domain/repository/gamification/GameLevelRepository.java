package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.entity.gamification.GameLevel;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.List;
import java.util.UUID;

public interface GameLevelRepository extends ReadOnlyRepository<GameLevel, UUID>, SavingRepository<GameLevel> {

    /** Del más fácil al más difícil. */
    List<GameLevel> findByGameCodeOrderByLevel(String gameCode);
}
