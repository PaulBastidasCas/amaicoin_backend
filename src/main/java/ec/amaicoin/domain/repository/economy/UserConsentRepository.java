package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.entity.economy.UserConsent;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.List;
import java.util.UUID;

public interface UserConsentRepository extends ReadOnlyRepository<UserConsent, UUID> {

    List<UserConsent> findByUserId(UUID userId);
}
