package ec.amaicoin.economy.profitability.infrastructure;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Los indicadores de un mes con entregas. {@code members}: estudiantes con el Pase. */
public record MonthlyIndicators(LocalDate month, long activeBuyers, long ordersDelivered, BigDecimal avgMoneyTicketUsd,
        BigDecimal avgStoreCoinTicketUsd, BigDecimal storeCoinOrdersPct, long members, long newUsers,
        long referralsRewarded) {
}
