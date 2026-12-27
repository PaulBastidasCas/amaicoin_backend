package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.view.gamification.GameLeaderboardRow;
import ec.amaicoin.domain.view.gamification.GameLeaderboardView;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface GameLeaderboardRepository extends Repository<GameLeaderboardView, UUID> {

    @Query("""
            select new ec.amaicoin.domain.view.gamification.GameLeaderboardRow(
                   v.gameCode, v.gameName, v.rankPosition, v.userId, v.publicName, v.bestScore,
                   v.reachedAt, v.bestLevel)
              from GameLeaderboardView v
             where v.gameCode = :gameCode
             order by v.rankPosition""")
    List<GameLeaderboardRow> findByGame(String gameCode);
}
