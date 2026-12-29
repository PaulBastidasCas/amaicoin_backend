package ec.amaicoin.commerce.refund.application;

import ec.amaicoin.domain.enums.CancelReason;
import ec.amaicoin.domain.enums.OrderStatus;
import ec.amaicoin.domain.view.commerce.AdminPendingRefundsView;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Un pago por DeUna sin entrega. Con {@code confirmed}, el dinero llegó y hay que devolverlo; si no, primero hay que
 * revisar si llegó: {@code claimedReference} es el número que escribió el cliente. Con {@code hasReceipt}, su captura se puede
 * mirar en /api/admin/payments/{id}/receipt. {@code receiptWasLate}: pagó, pero su captura llegó con el apartado ya vencido.
 * {@code referenceRepeated}: otro pedido dice ese número o ya se validó con él; antes de devolver, hay que ver de quién es.
 */
public record PendingRefund(UUID orderId, String orderCode, OrderStatus status, CancelReason cancelReason,
        BigDecimal totalAmount, boolean confirmed, String deunaReference, boolean hasReceipt, String customerName,
        String customerEmail, OffsetDateTime closedAt, String claimedReference, boolean receiptWasLate,
        boolean referenceRepeated) {

    static PendingRefund of(AdminPendingRefundsView v) {
        return new PendingRefund(v.getOrderId(), v.getOrderCode(), v.getStatus(), v.getCancelReason(),
                v.getTotalAmount(), v.getDeunaReference() != null, v.getDeunaReference(),
                v.getReceiptImageUrl() != null, v.getCustomerName(), v.getCustomerEmail(), v.getClosedAt(),
                v.getClaimedReference(), Boolean.TRUE.equals(v.isReceiptWasLate()),
                Boolean.TRUE.equals(v.isReferenceRepeated()));
    }
}
