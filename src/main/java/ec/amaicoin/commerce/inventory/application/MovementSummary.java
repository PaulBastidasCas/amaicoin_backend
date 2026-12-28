package ec.amaicoin.commerce.inventory.application;

import ec.amaicoin.domain.entity.commerce.InventoryMovement;
import ec.amaicoin.domain.enums.InventoryReason;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Un movimiento del libro de inventario. Los de pedidos y ventas los genera la base. */
public record MovementSummary(Long id, UUID productId, int delta, InventoryReason reason, UUID orderId,
        UUID directSaleId, String note, UUID createdBy, OffsetDateTime createdAt) {

    static MovementSummary of(InventoryMovement m) {
        return new MovementSummary(m.getId(), m.getProductId(), m.getDelta(), m.getReason(), m.getOrderId(),
                m.getDirectSaleId(), m.getNote(), m.getCreatedBy(), m.getCreatedAt());
    }
}
