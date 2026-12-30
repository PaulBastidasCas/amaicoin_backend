package ec.amaicoin.avatar.character.application;

import ec.amaicoin.db.api.avatar.CharacterRow;
import java.math.BigDecimal;
import java.util.UUID;

/** Un personaje que el estudiante ya puede usar. {@code priceTc} es lo que le cuesta ponérselo hoy: 0 si es gratis. */
public record CharacterOption(UUID productId, String name, String description, String imageUrl, String assetKey,
        boolean current, BigDecimal priceTc) {

    static CharacterOption of(CharacterRow p) {
        return new CharacterOption(p.productId(), p.characterName(), p.description(), p.imageUrl(), p.characterKey(),
                p.isCurrent(), p.changePriceTc());
    }
}
