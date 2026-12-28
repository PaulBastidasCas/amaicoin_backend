package ec.amaicoin.domain.repository.avatar;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.avatar.MonthlyAvatarLeaderboardView;
import java.util.List;
import java.util.UUID;

public interface MonthlyAvatarLeaderboardRepository extends ReadOnlyRepository<MonthlyAvatarLeaderboardView, UUID> {

    List<MonthlyAvatarLeaderboardView> findAllByOrderByRankPosition();
}
