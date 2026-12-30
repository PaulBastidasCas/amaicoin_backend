package ec.amaicoin.db.api.commerce;

import ec.amaicoin.domain.enums.AvatarRarity;
import ec.amaicoin.domain.enums.ProductType;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Un producto digital a la venta para el estudiante. Resultado de {@code fn_get_digital_catalog}. Si
 * {@code moneyAllowed} es falso, solo se paga con TiendaCoin.
 */
public record DigitalCatalogRow(UUID productId, String productName, String description, String imageUrl,
        BigDecimal price, BigDecimal coinPrice, int pointsReward, ProductType productType, Integer digitalAmount,
        String avatarSlot, String avatarAssetKey, AvatarRarity rarity, Integer maxSupply, Integer supplyLeft,
        boolean isSpecial, boolean membersOnly, String gameCode, boolean moneyAllowed) {
}
