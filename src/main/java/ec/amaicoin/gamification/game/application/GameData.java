package ec.amaicoin.gamification.game.application;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Las reglas comunes de un juego. {@code code} no cambia nunca: la PWA lo usa para saber qué juego abrir. Con
 * {@code rankingTopN} en 0, no tiene ranking. {@code version} es la que se leyó antes de editar; al crear, no se usa.
 */
public record GameData(
        @NotNull @Pattern(regexp = "[a-z0-9_]{2,30}", message = "usa de 2 a 30 minúsculas, números o _") String code,
        @NotBlank @Size(max = 60) String name,
        @Size(max = 250) String description,
        @Size(max = 500) @Pattern(regexp = "https://\\S+", message = "debe ser una dirección https") String imageUrl,
        @NotNull @Min(0) @Max(1000) Integer sortOrder,
        @NotNull Boolean active,
        @NotNull @Min(0) @Max(20) Integer dailyHearts,
        @Min(1) @Max(100) Integer maxSessionsPerDay,
        @NotNull @Min(0) @Max(50) Integer rankingTopN,
        UUID rankingRewardProductId,
        @NotNull @Min(1) @Max(10) Integer rankingRewardQuantity,
        @NotNull @PositiveOrZero @Digits(integer = 2, fraction = 6) BigDecimal rankingRewardTc,
        Long version) {
}
