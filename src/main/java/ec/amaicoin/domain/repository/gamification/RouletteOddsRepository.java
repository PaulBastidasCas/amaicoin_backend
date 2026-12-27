package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.gamification.RouletteOddsView;
import java.util.UUID;

public interface RouletteOddsRepository extends ReadOnlyRepository<RouletteOddsView, UUID> {
}
