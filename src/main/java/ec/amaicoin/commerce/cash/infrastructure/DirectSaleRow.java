package ec.amaicoin.commerce.cash.infrastructure;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Un producto vendido sin pedido. Con {@code voidedAt}, la venta se anuló. */
public record DirectSaleRow(UUID id, UUID productId, String productName, int quantity, BigDecimal unitPrice,
        BigDecimal lineTotal, OffsetDateTime createdAt, OffsetDateTime voidedAt, String voidNote) {
}
