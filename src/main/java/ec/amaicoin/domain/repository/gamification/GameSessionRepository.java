package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.entity.gamification.GameSession;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;

public interface GameSessionRepository extends ReadOnlyRepository<GameSession, UUID> {
}
