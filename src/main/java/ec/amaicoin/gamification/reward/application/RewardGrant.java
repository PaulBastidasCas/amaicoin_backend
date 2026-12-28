package ec.amaicoin.gamification.reward.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Regalar un producto: uno físico queda por retirar; corazones, giros o una prenda llegan al instante. Repetir
 * {@code requestKey} no lo entrega dos veces.
 */
public record RewardGrant(@NotNull UUID userId, @NotNull UUID productId, @NotNull @Positive @Max(20) Integer quantity,
        @NotBlank @Size(max = 200) String note,
        @NotNull @Pattern(regexp = "[A-Za-z0-9_.:-]{8,50}") String requestKey) {
}
