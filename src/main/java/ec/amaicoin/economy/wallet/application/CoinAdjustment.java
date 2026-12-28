package ec.amaicoin.economy.wallet.application;

import ec.amaicoin.domain.enums.CoinReason;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Un regalo (ADMIN_GRANT, siempre suma) o una corrección (ADMIN_ADJUSTMENT, suma o resta). El estudiante ve la nota en su
 * historial. Repetir {@code requestKey} no lo aplica dos veces.
 */
public record CoinAdjustment(@NotNull UUID userId, @NotNull @Digits(integer = 6, fraction = 6) BigDecimal amount,
        @NotNull CoinReason reason, @NotBlank @Size(max = 200) String note,
        @NotNull @Pattern(regexp = "[A-Za-z0-9_.:-]{8,50}") String requestKey) {
}
