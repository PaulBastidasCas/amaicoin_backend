package ec.amaicoin.commerce.shift.application;

import ec.amaicoin.domain.view.commerce.AdminUnclaimedOrdersView;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Un pedido pagado por DeUna que nadie retiró a tiempo. */
public record UnclaimedOrder(UUID orderId, String orderCode, String customerName, String customerEmail,
        String locationName, String cartName, LocalDate serviceDate, OffsetDateTime pickupUntil, Integer daysOverdue,
        BigDecimal totalAmount, String deunaReference, String itemsSummary) {

    static UnclaimedOrder of(AdminUnclaimedOrdersView v) {
        return new UnclaimedOrder(v.getOrderId(), v.getOrderCode(), v.getCustomerName(), v.getCustomerEmail(),
                v.getLocationName(), v.getCartName(), v.getServiceDate(), v.getPickupUntil(), v.getDaysOverdue(),
                v.getTotalAmount(), v.getDeunaReference(), v.getItemsSummary());
    }
}
