package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.entity.gamification.PhysicalCode;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.UUID;

public interface PhysicalCodeRepository
        extends ReadOnlyRepository<PhysicalCode, UUID>, SavingRepository<PhysicalCode> {
}
