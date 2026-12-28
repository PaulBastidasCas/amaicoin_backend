package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.entity.gamification.PhysicalCode;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface PhysicalCodeRepository
        extends ReadOnlyRepository<PhysicalCode, UUID>, SavingRepository<PhysicalCode> {

    Slice<PhysicalCode> findAllByOrderByCreatedAtDescCodeAsc(Pageable page);
}
