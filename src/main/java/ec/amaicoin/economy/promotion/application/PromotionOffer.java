package ec.amaicoin.economy.promotion.application;

import ec.amaicoin.db.api.economy.PromotionRow;
import ec.amaicoin.domain.enums.ProductType;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Una promoción vigente. Se paga solo con TiendaCoin. A un invitado no le trae {@code unitsLeftForUser}. */
public record PromotionOffer(UUID id, String code, String name, String description, String imageUrl,
        OffsetDateTime endsAt, List<OfferedProduct> products) {

    /** Sin {@code unitsLeft...}, ese cupo no tiene límite. */
    public record OfferedProduct(UUID productId, String name, ProductType type, String imageUrl, BigDecimal listPrice,
            BigDecimal coinPrice, Integer maxUnitsPerUser, Integer unitsLeftForUser, Integer unitsLeftTotal,
            boolean membersOnly) {

        private static OfferedProduct of(PromotionRow f) {
            return new OfferedProduct(f.productId(), f.productName(), f.productType(), f.imageUrl(), f.listPrice(),
                    f.coinPrice(), f.maxUnitsPerUser(), f.unitsLeftForUser(), f.unitsLeftTotal(), f.membersOnly());
        }
    }

    /** @param filas los productos de una misma promoción */
    static PromotionOffer of(List<PromotionRow> filas) {
        PromotionRow primera = filas.getFirst();
        return new PromotionOffer(primera.promotionId(), primera.promotionCode(), primera.promotionName(),
                primera.description(), primera.promotionImageUrl(), primera.endsAt(),
                filas.stream().map(OfferedProduct::of).toList());
    }
}
