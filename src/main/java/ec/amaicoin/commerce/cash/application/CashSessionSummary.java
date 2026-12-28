package ec.amaicoin.commerce.cash.application;

import ec.amaicoin.domain.view.commerce.CashSessionsView;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Una caja. {@code registeredSalesAmount} es la parte de las ventas directas que se anotó producto por producto. */
public record CashSessionSummary(UUID id, LocalDate businessDate, UUID cartId, String cartName, String locationName,
        UUID scheduleId, String slotName, LocalTime startTime, LocalTime endTime, boolean open,
        BigDecimal openingAmount, BigDecimal appCashAmount, Long appCashOrders, BigDecimal directSalesAmount,
        BigDecimal registeredSalesAmount, BigDecimal expectedAmount, BigDecimal countedAmount, BigDecimal difference,
        String note, String openedByName, OffsetDateTime openedAt, String closedByName, OffsetDateTime closedAt) {

    static CashSessionSummary of(CashSessionsView v) {
        return new CashSessionSummary(v.getCashSessionId(), v.getBusinessDate(), v.getCartId(), v.getCartName(),
                v.getLocationName(), v.getScheduleId(), v.getSlotName(), v.getStartTime(), v.getEndTime(),
                v.getClosedAt() == null, v.getOpeningAmount(), v.getAppCashAmount(), v.getAppCashOrders(),
                v.getDirectSalesAmount(), v.getRegisteredSalesAmount(), v.getExpectedAmount(), v.getCountedAmount(),
                v.getDifference(), v.getNote(), v.getOpenedByName(), v.getOpenedAt(), v.getClosedByName(),
                v.getClosedAt());
    }
}
