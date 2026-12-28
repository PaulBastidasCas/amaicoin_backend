package ec.amaicoin.commerce.dispatch.application;

import ec.amaicoin.domain.enums.OrderStatus;
import ec.amaicoin.domain.enums.PaymentMethod;
import ec.amaicoin.domain.view.commerce.VendorActiveOrdersView;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Un pedido por entregar. {@code digitalOnly}: solo hay que cobrar. {@code carriedOver}: quedó de un turno anterior. El
 * código secreto no viene: lo muestra el cliente.
 */
public record VendorOrder(UUID orderId, String orderCode, UUID cartId, String cartName, String locationName,
        LocalDate serviceDate, String slotName, LocalTime startTime, LocalTime endTime, String customerName,
        String customerCedulaMasked, String customerType, PaymentMethod paymentMethod, String paymentLabel,
        OrderStatus status, BigDecimal totalAmount, BigDecimal totalCoins, BigDecimal amountToCollect,
        String itemsSummary, OffsetDateTime createdAt, OffsetDateTime pickupUntil, Boolean carriedOver,
        Boolean digitalOnly) {

    static VendorOrder of(VendorActiveOrdersView v) {
        return new VendorOrder(v.getOrderId(), v.getOrderCode(), v.getCartId(), v.getCartName(), v.getLocationName(),
                v.getServiceDate(), v.getSlotName(), v.getStartTime(), v.getEndTime(), v.getCustomerName(),
                v.getCustomerCedulaMasked(), v.getCustomerType(), v.getPaymentMethod(), v.getPaymentLabel(),
                v.getStatus(), v.getTotalAmount(), v.getTotalCoins(), v.getAmountToCollect(), v.getItemsSummary(),
                v.getCreatedAt(), v.getPickupUntil(), v.isCarriedOver(), v.isDigitalOnly());
    }
}
