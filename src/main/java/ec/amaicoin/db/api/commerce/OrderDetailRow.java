package ec.amaicoin.db.api.commerce;

import ec.amaicoin.domain.enums.CancelReason;
import ec.amaicoin.domain.enums.OrderStatus;
import ec.amaicoin.domain.enums.PaymentMethod;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Una línea de un pedido propio, con lo del pedido repetido en todas. Resultado de {@code fn_order_detail}. */
public record OrderDetailRow(UUID orderId, String orderCode, OrderStatus status, PaymentMethod paymentMethod,
        BigDecimal totalAmount, BigDecimal totalCoins, String qrToken, String pickupCode, OffsetDateTime createdAt,
        LocalDate serviceDate, OffsetDateTime pickupUntil, String locationName, String cartName, String slotName,
        LocalTime startTime, LocalTime endTime, CancelReason cancelReason, OffsetDateTime refundedAt,
        OffsetDateTime receiptDueAt, OffsetDateTime receiptSentAt, OffsetDateTime receiptRetryUntil,
        OffsetDateTime freeCancelUntil, UUID itemId, UUID productId, String productName, int quantity,
        BigDecimal unitPrice, BigDecimal unitCoins, BigDecimal lineTotal, boolean isFreeReward) {
}
