package ec.amaicoin.economy.profitability.infrastructure;

import java.math.BigDecimal;

/**
 * Lo que costaría la fidelización ese mes con los parámetros de hoy. {@code loyaltyCostUsd} es el costo de los productos que
 * se pagarían con monedas, y {@code finalMarginUsd}, lo que queda después de él.
 */
public record Simulation(BigDecimal salesUsd, BigDecimal grossMarginUsd, BigDecimal passIncomeUsd,
        BigDecimal coinsIssued, BigDecimal coinsSpent, BigDecimal coinsUnused, BigDecimal deliveredValueUsd,
        BigDecimal loyaltyCostUsd, BigDecimal finalMarginUsd, BigDecimal loyaltyCostPct) {
}
