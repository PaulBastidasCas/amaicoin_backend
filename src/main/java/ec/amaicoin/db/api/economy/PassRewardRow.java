package ec.amaicoin.db.api.economy;

import ec.amaicoin.domain.enums.AvatarRarity;
import ec.amaicoin.domain.enums.PassTrack;
import java.math.BigDecimal;
import java.util.UUID;

/** Un premio de la temporada en curso. Resultado de {@code fn_get_pass_rewards}. */
public record PassRewardRow(int level, PassTrack track, UUID productId, String productName, String imageUrl,
        String avatarAssetKey, AvatarRarity rarity, Integer units, BigDecimal storeCoin, boolean isGranted,
        BigDecimal duplicateTc) {
}
