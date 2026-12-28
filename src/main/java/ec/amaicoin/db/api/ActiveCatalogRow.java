package ec.amaicoin.db.api;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.UUID;

/** Un producto físico que se puede pedir en un turno. Resultado de {@code fn_get_active_catalog}. */
public record ActiveCatalogRow(UUID cartId, String cartName, UUID scheduleId, String slotName, LocalTime startTime,
        LocalTime endTime, UUID productId, String productName, String description, String imageUrl, BigDecimal price,
        BigDecimal coinPrice, int pointsReward, boolean isSpecial, boolean membersOnly, int availableStock) {
}
