package ec.amaicoin.commerce.catalog.application;

import ec.amaicoin.domain.entity.commerce.Product;
import ec.amaicoin.domain.enums.AvatarRarity;
import ec.amaicoin.domain.enums.ProductType;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Un producto como lo ve el administrador, con su costo. */
public record ProductSummary(UUID id, String name, String description, String imageUrl, BigDecimal price,
        BigDecimal coinPrice, BigDecimal unitCost, Integer pointsReward, ProductType type, Integer digitalAmount,
        String gameCode, String avatarSlot, String avatarAssetKey, AvatarRarity rarity, Integer maxSupply,
        boolean exclusive, boolean special, boolean requiresPromotion, boolean membersOnly, boolean passOnly,
        boolean active, long version, OffsetDateTime updatedAt) {

    static ProductSummary of(Product p) {
        return new ProductSummary(p.getId(), p.getName(), p.getDescription(), p.getImageUrl(), p.getPrice(),
                p.getCoinPrice(), p.getUnitCost(), p.getPointsReward(), p.getType(), p.getDigitalAmount(),
                p.getGameCode(), p.getAvatarSlot(), p.getAvatarAssetKey(), p.getRarity(), p.getMaxSupply(),
                p.isExclusive(), p.isSpecial(), p.isRequiresPromotion(), p.isMembersOnly(), p.isPassOnly(),
                p.isActive(), p.getVersion(), p.getUpdatedAt());
    }
}
