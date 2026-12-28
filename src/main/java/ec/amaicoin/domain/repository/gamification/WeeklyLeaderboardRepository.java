package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.gamification.WeeklyLeaderboardView;
import java.util.List;
import java.util.UUID;

public interface WeeklyLeaderboardRepository extends ReadOnlyRepository<WeeklyLeaderboardView, UUID> {

    List<WeeklyLeaderboardView> findAllByOrderByRankPosition();
}
