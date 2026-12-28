package ec.amaicoin.avatar.wardrobe.infrastructure;

import ec.amaicoin.domain.enums.AvatarRarity;
import ec.amaicoin.domain.enums.RewardSource;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Una prenda del estudiante. En las ediciones limitadas, es la copia {@code serialNumber} de {@code maxSupply}. Si
 * {@code wearable} es falso, el administrador apagó ese espacio y por ahora no se puede usar.
 */
public record WardrobeItem(UUID productId, String name, String description, String imageUrl, String slot,
        String slotName, String assetKey, AvatarRarity rarity, Integer serialNumber, Integer maxSupply,
        RewardSource acquiredVia, OffsetDateTime acquiredAt, boolean equipped, boolean wearable) {
}
