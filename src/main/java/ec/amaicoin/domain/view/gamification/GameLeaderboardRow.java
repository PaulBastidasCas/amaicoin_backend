package ec.amaicoin.domain.view.gamification;

import ec.amaicoin.domain.enums.GameDifficulty;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Una fila de {@link GameLeaderboardView}. */
public record GameLeaderboardRow(String gameCode, String gameName, Integer rankPosition, UUID userId,
            String publicName, Integer bestScore, OffsetDateTime reachedAt, GameDifficulty bestLevel) {
}
