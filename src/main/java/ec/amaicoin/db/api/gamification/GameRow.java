package ec.amaicoin.db.api.gamification;

import ec.amaicoin.domain.enums.GameDifficulty;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** Un juego encendido y lo que le toca al estudiante de la sesión. Resultado de {@code fn_get_games}. */
public record GameRow(String gameCode, String gameName, String description, String imageUrl, int dailyHearts,
        Integer hearts, Integer extraHearts, OffsetDateTime heartsResetAt, GameDifficulty unlockedLevel,
        Integer winStreak, int winsToLevelUp, OffsetDateTime levelResetsAt, int rankingTopN, String rankingPrizeName,
        Integer rankingRewardQuantity, BigDecimal rankingRewardTc, Integer sessionsLeftToday, Integer bestScore,
        Integer weekBestScore, Integer weekPosition, BigDecimal coinsLeftToday) {
}
