package ec.amaicoin.gamification.wallet.application;

import ec.amaicoin.domain.enums.WalletCurrency;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Un regalo o una corrección de puntos, giros, cambios de personaje o corazones. {@code gameCode} va solo con los
 * corazones, que son de cada juego. Repetir {@code requestKey} no lo aplica dos veces.
 */
public record WalletAdjustment(@NotNull UUID userId, @NotNull WalletCurrency currency, @NotNull Integer delta,
        @Size(max = 30) String gameCode, @NotBlank @Size(max = 200) String note,
        @NotNull @Pattern(regexp = "[A-Za-z0-9_.:-]{8,50}") String requestKey) {
}
