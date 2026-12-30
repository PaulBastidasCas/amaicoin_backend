package ec.amaicoin.commerce.order.application;

import ec.amaicoin.db.api.commerce.OrderDetailRow;
import ec.amaicoin.domain.entity.commerce.CustomerOrder;
import ec.amaicoin.domain.entity.commerce.OrderItem;
import ec.amaicoin.domain.enums.CancelReason;
import ec.amaicoin.domain.enums.OrderStatus;
import ec.amaicoin.domain.enums.PaymentMethod;
import ec.amaicoin.domain.view.commerce.PlacedOrder;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Un pedido como lo ve su dueño. {@code qrToken} y {@code pickupCode} son secretos: con cualquiera de los dos se retira.
 * {@code receiptDueAt}: hasta cuándo se aparta un pedido por DeUna que espera su captura; vacío si ya llegó o venció. Anulado y
 * con {@code receiptSentAt}, pagó y le deben devolver su dinero, salvo que su comprobante se rechazara. {@code receiptRetryUntil}:
 * hasta cuándo puede cambiar su captura, una sola vez. {@code freeCancelUntil}: en efectivo, hasta cuándo se anula sin que cuente
 * como una falta; con TiendaCoin, hasta cuándo se puede anular. La PWA lo avisa antes.
 */
public record OrderDetail(UUID id, String orderCode, OrderStatus status, PaymentMethod paymentMethod,
        BigDecimal totalAmount, BigDecimal totalCoins, String qrToken, String pickupCode, OffsetDateTime createdAt,
        LocalDate serviceDate, OffsetDateTime pickupUntil, Pickup pickup, CancelReason cancelReason,
        OffsetDateTime refundedAt, OffsetDateTime receiptDueAt, OffsetDateTime receiptSentAt,
        OffsetDateTime receiptRetryUntil, OffsetDateTime freeCancelUntil, List<Line> items) {

    /** Dónde y cuándo se retira. Vacío si el pedido es solo digital. */
    public record Pickup(String locationName, String cartName, String slotName, LocalTime startTime,
            LocalTime endTime) {
    }

    public record Line(UUID id, UUID productId, String productName, int quantity, BigDecimal unitPrice,
            BigDecimal unitCoins, BigDecimal lineTotal, boolean freeReward) {

        static Line of(OrderItem linea) {
            return new Line(linea.getId(), linea.getProductId(), linea.getProductName(), linea.getQuantity(),
                    linea.getUnitPrice(), linea.getUnitCoins(), linea.getLineTotal(), linea.isFreeReward());
        }

        static Line of(OrderDetailRow fila) {
            return new Line(fila.itemId(), fila.productId(), fila.productName(), fila.quantity(), fila.unitPrice(),
                    fila.unitCoins(), fila.lineTotal(), fila.isFreeReward());
        }
    }

    /** @param filas las líneas de un mismo pedido. La base ya dejó vacíos los plazos que no le tocan: son las reglas de abajo. */
    static OrderDetail of(List<OrderDetailRow> filas) {
        OrderDetailRow o = filas.getFirst();
        Pickup retiro = o.slotName() == null ? null : new Pickup(o.locationName(), o.cartName(), o.slotName(), o.startTime(),
                o.endTime());
        return new OrderDetail(o.orderId(), o.orderCode(), o.status(), o.paymentMethod(), o.totalAmount(), o.totalCoins(),
                o.qrToken(), o.pickupCode(), o.createdAt(), o.serviceDate(), o.pickupUntil(), retiro, o.cancelReason(),
                o.refundedAt(), o.receiptDueAt(), o.receiptSentAt(), o.receiptRetryUntil(), o.freeCancelUntil(),
                filas.stream().map(Line::of).toList());
    }

    static OrderDetail of(PlacedOrder pedido, List<OrderItem> lineas) {
        CustomerOrder o = pedido.order();
        Pickup retiro = o.getScheduleId() == null ? null : new Pickup(pedido.locationName(), pedido.cartName(),
                pedido.slotName(), pedido.startTime(), pedido.endTime());
        boolean conPlazoParaAnular = o.getStatus() == OrderStatus.PENDING_CASH
                || o.getStatus() == OrderStatus.VERIFIED && o.getPaymentMethod() == PaymentMethod.STORE_COIN;
        boolean esperaCaptura = o.getStatus() == OrderStatus.PENDING_VERIFICATION && o.getReceiptSha256() == null;
        return new OrderDetail(o.getId(), o.getOrderCode(), o.getStatus(), o.getPaymentMethod(), o.getTotalAmount(),
                o.getTotalCoins(), o.getQrToken(), o.getPickupCode(), o.getCreatedAt(), o.getServiceDate(),
                o.getPickupUntil(), retiro, o.getCancelReason(), o.getRefundedAt(),
                esperaCaptura ? o.getReceiptDueAt() : null, o.getReceiptSentAt(),
                o.getStatus() == OrderStatus.PENDING_VERIFICATION ? o.getReceiptRetryUntil() : null,
                conPlazoParaAnular ? o.getFreeCancelUntil() : null,
                lineas.stream().map(Line::of).toList());
    }
}
