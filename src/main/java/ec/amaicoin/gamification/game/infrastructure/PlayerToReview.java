package ec.amaicoin.gamification.game.infrastructure;

import ec.amaicoin.domain.enums.GameDifficulty;
import java.math.BigDecimal;
import java.util.UUID;

/** Un estudiante que gana demasiado para ser verdad en un nivel. */
public record PlayerToReview(UUID userId, String fullName, String email, String gameName, GameDifficulty level,
        long sessions, long won, BigDecimal winPct, BigDecimal storeCoinPaid, long bonusPrizes) {
}
