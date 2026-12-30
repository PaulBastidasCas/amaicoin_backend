package ec.amaicoin.db.api.gamification;

import ec.amaicoin.domain.enums.GameDifficulty;
import java.math.BigDecimal;
import java.util.UUID;

/** Un nivel de un juego encendido. Resultado de {@code fn_get_game_levels}. {@code difficulty} es JSON. */
public record GameLevelRow(String gameCode, GameDifficulty level, int roundSeconds, int roundHearts, int goalScore,
        BigDecimal rewardTc, int winsToLevelUp, UUID bonusProductId, String bonusName, String bonusImageUrl,
        String bonusAssetKey, Integer bonusQuantity, boolean bonusAvailable, String difficulty, boolean isUnlocked) {
}
