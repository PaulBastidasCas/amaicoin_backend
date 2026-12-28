package ec.amaicoin.gamification.game.infrastructure;

import ec.amaicoin.domain.enums.GameDifficulty;
import java.math.BigDecimal;

/** El uso de un nivel. Si casi todos ganan, es demasiado fácil; si casi nadie, demasiado difícil. */
public record GameUsage(String gameCode, String gameName, GameDifficulty level, long sessions, long players, long won,
        long lost, long abandoned, long expired, long flagged, long voided, BigDecimal winPct, BigDecimal avgSeconds,
        BigDecimal avgScore, Integer bestScore, BigDecimal storeCoinPaid, long heartsLost, long levelUps,
        long bonusPrizes) {
}
