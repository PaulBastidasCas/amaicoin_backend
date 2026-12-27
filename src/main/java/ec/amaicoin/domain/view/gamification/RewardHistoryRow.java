package ec.amaicoin.domain.view.gamification;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Una fila de {@link RewardHistoryView}. */
public record RewardHistoryRow(UUID userId, String source, String reward, BigDecimal quantity,
            OffsetDateTime createdAt) {
}
