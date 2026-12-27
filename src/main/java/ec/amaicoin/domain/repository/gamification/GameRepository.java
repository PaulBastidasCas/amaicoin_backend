package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.entity.gamification.Game;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;

public interface GameRepository extends ReadOnlyRepository<Game, String>, SavingRepository<Game> {
}
