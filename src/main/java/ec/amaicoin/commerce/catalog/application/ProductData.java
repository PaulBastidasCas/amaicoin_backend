package ec.amaicoin.commerce.catalog.application;

import ec.amaicoin.domain.enums.AvatarRarity;
import ec.amaicoin.domain.enums.ProductType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Lo que escribe el administrador de un producto. Las combinaciones válidas las comprueba la base. {@code version} es la
 * que se leyó antes de editar; al crear, no se usa.
 */
public record ProductData(
        @NotBlank @Size(max = 120) String name,
        @Size(max = 2000) String description,
        @Size(max = 500) @Pattern(regexp = "https://\\S+", message = "debe ser una dirección https") String imageUrl,
        @PositiveOrZero @Digits(integer = 6, fraction = 2) BigDecimal price,
        @PositiveOrZero @Digits(integer = 6, fraction = 2) BigDecimal coinPrice,
        @PositiveOrZero @Digits(integer = 6, fraction = 2) BigDecimal unitCost,
        @PositiveOrZero Integer pointsReward,
        @NotNull ProductType type,
        Integer digitalAmount,
        @Size(max = 30) String gameCode,
        @Size(max = 20) String avatarSlot,
        @Size(max = 80) String avatarAssetKey,
        AvatarRarity rarity,
        Integer maxSupply,
        Boolean exclusive,
        Boolean special,
        Boolean requiresPromotion,
        Boolean membersOnly,
        Boolean passOnly,
        Boolean active,
        Long version) {
}
