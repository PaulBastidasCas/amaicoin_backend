package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.gamification.UserGameProfileView;
import java.util.UUID;

public interface UserGameProfileRepository extends ReadOnlyRepository<UserGameProfileView, UUID> {
}
