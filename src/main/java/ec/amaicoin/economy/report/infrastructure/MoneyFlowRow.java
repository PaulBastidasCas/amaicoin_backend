package ec.amaicoin.economy.report.infrastructure;

import java.math.BigDecimal;
import java.time.LocalDate;

/** El dinero de un día por un concepto. Lo devuelto viene en negativo. */
public record MoneyFlowRow(LocalDate businessDate, String concept, String method, long operations,
        BigDecimal amountUsd) {
}
