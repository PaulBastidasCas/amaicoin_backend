package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.entity.gamification.CodeRedemption;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;

public interface CodeRedemptionRepository extends ReadOnlyRepository<CodeRedemption, UUID> {
}
