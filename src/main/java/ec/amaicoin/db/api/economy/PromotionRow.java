package ec.amaicoin.db.api.economy;

import ec.amaicoin.domain.enums.ProductType;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Un producto de una promoción vigente. Resultado de {@code fn_get_promotions}. {@code imageUrl} es la del producto;
 * {@code promotionImageUrl}, la de la promoción.
 */
public record PromotionRow(UUID promotionId, String promotionCode, String promotionName, String description,
        String promotionImageUrl, String imageUrl, OffsetDateTime endsAt, UUID productId, String productName, ProductType productType,
        BigDecimal listPrice, BigDecimal coinPrice, Integer maxUnitsPerUser, Integer unitsLeftForUser,
        Integer unitsLeftTotal, boolean membersOnly) {
}
