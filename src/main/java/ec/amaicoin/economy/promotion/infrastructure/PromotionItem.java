package ec.amaicoin.economy.promotion.infrastructure;

import java.math.BigDecimal;
import java.util.UUID;

/** Un producto de una promoción. {@code unitsSold} cuenta lo pedido y no anulado. */
public record PromotionItem(UUID productId, String productName, BigDecimal listPrice, BigDecimal coinPrice,
        Integer maxUnitsPerUser, Integer maxUnitsTotal, long unitsSold) {
}
