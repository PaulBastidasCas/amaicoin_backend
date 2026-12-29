package ec.amaicoin.commerce.payment.application;

import ec.amaicoin.domain.view.commerce.AdminPendingVerificationsView;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Un comprobante por validar. {@code verifyBefore} es cuando el pedido vence si nadie lo revisa. {@code claimedReference} es el
 * número que escribió el cliente: hay que encontrarlo en DeUna. {@code referenceRepeated}: otro pedido dice el
 * mismo o ya se validó con él, y uno de los dos no es suyo.
 */
public record PendingReceipt(UUID orderId, String orderCode, OffsetDateTime createdAt, Integer minutesWaiting,
        LocalDate serviceDate, String slotName, String customerName, BigDecimal totalAmount,
        OffsetDateTime verifyBefore, Integer previousFakes, OffsetDateTime receiptSentAt, String claimedReference,
        Boolean referenceRepeated) {

    static PendingReceipt of(AdminPendingVerificationsView v) {
        return new PendingReceipt(v.getOrderId(), v.getOrderCode(), v.getCreatedAt(), v.getMinutesWaiting(),
                v.getServiceDate(), v.getSlotName(), v.getCustomerName(), v.getTotalAmount(), v.getVerifyBefore(),
                v.getPreviousFakes(), v.getReceiptSentAt(), v.getClaimedReference(), v.isReferenceRepeated());
    }
}
