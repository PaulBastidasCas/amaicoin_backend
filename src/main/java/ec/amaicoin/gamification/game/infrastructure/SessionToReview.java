package ec.amaicoin.gamification.game.infrastructure;

import com.fasterxml.jackson.annotation.JsonRawValue;
import ec.amaicoin.domain.enums.GameDifficulty;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Una partida sospechosa. {@code limitPct}: qué tan cerca estuvo del máximo creíble; más de 100, lo pasó. */
public record SessionToReview(UUID sessionId, String gameName, String fullName, String email, int score,
        BigDecimal seconds, BigDecimal limitPct, boolean flagged, BigDecimal rewardStoreCoin,
        @JsonRawValue String details, OffsetDateTime finishedAt, GameDifficulty level, boolean won) {
}
