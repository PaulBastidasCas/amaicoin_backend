package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.entity.gamification.GameSession;
import ec.amaicoin.domain.enums.GameSessionStatus;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

public interface GameSessionRepository extends ReadOnlyRepository<GameSession, UUID> {

    Optional<GameSession> findByUserIdAndStatusAndExpiresAtAfter(UUID userId, GameSessionStatus status,
            OffsetDateTime moment);
}
