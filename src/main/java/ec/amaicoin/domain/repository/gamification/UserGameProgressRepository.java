package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.entity.gamification.UserGameProgress;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;

public interface UserGameProgressRepository extends ReadOnlyRepository<UserGameProgress, UUID> {
}
