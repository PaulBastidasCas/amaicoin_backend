package ec.amaicoin.db.api.commerce;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.UUID;

/**
 * Un producto físico que se puede pedir en un turno. Resultado de {@code fn_get_active_catalog}. {@code availableStock} es
 * lo que queda en el carrito, y {@code reservableUnits}, cuántas puede apartar ahora quien consulta si no paga con
 * TiendaCoin: pedir más responde AP013, así que la PWA debe respetarlo antes de que alguien transfiera.
 */
public record ActiveCatalogRow(UUID cartId, String cartName, UUID scheduleId, String slotName, LocalTime startTime,
        LocalTime endTime, UUID productId, String productName, String description, String imageUrl, BigDecimal price,
        BigDecimal coinPrice, int pointsReward, boolean isSpecial, boolean membersOnly, int availableStock,
        int reservableUnits) {
}
