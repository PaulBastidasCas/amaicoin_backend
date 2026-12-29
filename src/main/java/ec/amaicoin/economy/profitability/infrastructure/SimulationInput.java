package ec.amaicoin.economy.profitability.infrastructure;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;

/**
 * Los supuestos de un mes. {@code unusedCoinsPct}: qué parte de las monedas vence o no se gasta. {@code extraCoins}: las que
 * se darán en juegos, rankings y códigos. {@code memberSalesPct}: qué parte de las ventas hacen los miembros del Pase.
 */
public record SimulationInput(
        @NotNull @PositiveOrZero @Digits(integer = 9, fraction = 2) BigDecimal salesUsd,
        @NotNull @PositiveOrZero @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal grossMarginPct,
        @NotNull @PositiveOrZero @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal unusedCoinsPct,
        @NotNull @PositiveOrZero @Digits(integer = 9, fraction = 6) BigDecimal extraCoins,
        @NotNull @PositiveOrZero @DecimalMax("1000000") Integer passMembers,
        @NotNull @PositiveOrZero @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal memberSalesPct,
        @NotNull @PositiveOrZero @DecimalMax("1000000") Integer paidReferrals) {
}
