package ec.amaicoin.domain.repository.avatar;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.avatar.MonthlyAvatarLeaderboardView;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;

public interface MonthlyAvatarLeaderboardRepository extends ReadOnlyRepository<MonthlyAvatarLeaderboardView, UUID> {

    /** Los primeros puestos y, si está más abajo, el de ese estudiante. */
    @Query("select v from MonthlyAvatarLeaderboardView v where v.rankPosition <= :top or v.userId = :userId order by v.rankPosition")
    List<MonthlyAvatarLeaderboardView> findTopAndOwn(int top, UUID userId);
}
