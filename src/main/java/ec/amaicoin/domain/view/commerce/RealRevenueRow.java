package ec.amaicoin.domain.view.commerce;

import ec.amaicoin.domain.enums.PaymentMethod;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Una fila de {@link AdminRealRevenueView}. */
public record RealRevenueRow(LocalDate businessDate, UUID cartId, String cartName, String locationName,
            PaymentMethod paymentMethod, Long totalOrdersDelivered, BigDecimal goodsRevenue, BigDecimal realRevenue) {
}
