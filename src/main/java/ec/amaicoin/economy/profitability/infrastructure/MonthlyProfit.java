package ec.amaicoin.economy.profitability.infrastructure;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * La rentabilidad de un mes, que se nombra con su primer día. {@code netCashUsd} es el dinero de lo entregado. Si
 * {@code linesWithoutCost} no es cero, el margen está inflado: hay productos vendidos sin su costo. Lo que empieza con
 * {@code direct} son las ventas sin la app, registradas producto por producto.
 */
public record MonthlyProfit(LocalDate month, BigDecimal goodsSoldMoneyUsd, BigDecimal goodsSoldStoreCoinUsd,
        BigDecimal digitalSoldMoneyUsd, BigDecimal passSoldUsd, BigDecimal directSalesUsd,
        BigDecimal costOfGoodsUsd, BigDecimal directCostUsd,
        BigDecimal grossMarginUsd, long linesWithoutCost, BigDecimal netCashUsd, BigDecimal storeCoinIssued,
        BigDecimal storeCoinGameIssued, BigDecimal storeCoinReferralIssued, BigDecimal storeCoinSpent,
        BigDecimal storeCoinExpired) {
}
