package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.entity.gamification.RouletteSpin;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface RouletteSpinRepository extends ReadOnlyRepository<RouletteSpin, UUID> {

    Slice<RouletteSpin> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable page);
}
