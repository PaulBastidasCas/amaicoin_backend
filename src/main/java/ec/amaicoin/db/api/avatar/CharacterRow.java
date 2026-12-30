package ec.amaicoin.db.api.avatar;

import java.math.BigDecimal;
import java.util.UUID;

/** Un personaje que el estudiante de la sesión puede usar. Resultado de {@code fn_my_characters}. */
public record CharacterRow(UUID productId, String characterName, String description, String imageUrl,
        String characterKey, boolean isCurrent, BigDecimal changePriceTc) {
}
