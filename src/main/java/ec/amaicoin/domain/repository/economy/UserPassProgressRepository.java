package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.entity.economy.UserPassProgress;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;

public interface UserPassProgressRepository extends ReadOnlyRepository<UserPassProgress, UUID> {
}
