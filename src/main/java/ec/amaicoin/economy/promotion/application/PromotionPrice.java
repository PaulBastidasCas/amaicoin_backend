package ec.amaicoin.economy.promotion.application;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

/** El precio en TiendaCoin de un producto en una promoción y sus cupos. Sin cupo, no hay límite. */
public record PromotionPrice(@NotNull @Positive @Digits(integer = 6, fraction = 2) BigDecimal coinPrice,
        @Positive Integer maxUnitsPerUser, @Positive Integer maxUnitsTotal) {
}
