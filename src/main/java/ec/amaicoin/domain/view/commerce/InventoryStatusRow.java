package ec.amaicoin.domain.view.commerce;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Una fila de {@link InventoryStatusView}. */
public record InventoryStatusRow(UUID cartId, String cartName, UUID productId, String productName, Integer stock,
            Integer minStock, Boolean needsRestock, OffsetDateTime updatedAt) {
}
