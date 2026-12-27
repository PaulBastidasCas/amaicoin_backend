package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.entity.gamification.RouletteSpin;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;

public interface RouletteSpinRepository extends ReadOnlyRepository<RouletteSpin, UUID> {
}
