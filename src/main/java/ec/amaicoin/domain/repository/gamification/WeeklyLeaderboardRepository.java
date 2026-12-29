package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.gamification.WeeklyLeaderboardView;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;

public interface WeeklyLeaderboardRepository extends ReadOnlyRepository<WeeklyLeaderboardView, UUID> {

    /** Los primeros puestos y, si está más abajo, el de ese estudiante. */
    @Query("select v from WeeklyLeaderboardView v where v.rankPosition <= :top or v.userId = :userId order by v.rankPosition")
    List<WeeklyLeaderboardView> findTopAndOwn(int top, UUID userId);
}
