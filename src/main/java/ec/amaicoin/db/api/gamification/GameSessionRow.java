package ec.amaicoin.db.api.gamification;

import ec.amaicoin.domain.enums.GameDifficulty;
import ec.amaicoin.domain.enums.GameSessionStatus;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Una partida, como la devuelven {@code fn_game_start}, {@code fn_game_finish} y {@code fn_game_abandon}. */
public record GameSessionRow(UUID id, String gameCode, GameDifficulty level, GameSessionStatus status, int roundHearts,
        int roundSeconds, int minSeconds, int goalScore, OffsetDateTime startedAt, OffsetDateTime expiresAt,
        BigDecimal rewardTc, Boolean won, Integer heartsLeft, Integer score, BigDecimal rewardStoreCoin,
        GameDifficulty unlockedLevel, UUID bonusProductId) {
}
