package ec.amaicoin.gamification.roulette.application;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Un premio de la ruleta. Sin {@code productId} es «sigue participando». {@code weight} es su peso: uno de 20 sale el doble
 * que uno de 10.
 */
public record PrizeData(@NotBlank @Size(max = 100) String label, @Size(max = 30) String tier, UUID productId,
        @NotNull @Positive Integer quantity, @NotNull @Positive @Digits(integer = 5, fraction = 3) BigDecimal weight,
        @NotNull Boolean active) {
}
