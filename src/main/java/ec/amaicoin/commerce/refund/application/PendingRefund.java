package ec.amaicoin.commerce.refund.application;

import ec.amaicoin.domain.enums.CancelReason;
import ec.amaicoin.domain.enums.OrderStatus;
import ec.amaicoin.domain.view.commerce.AdminPendingRefundsView;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Un pago por DeUna sin entrega. Con {@code confirmed}, el dinero llegó y hay que devolverlo; si no, primero hay que
 * revisar si llegó. Con {@code hasReceipt}, su captura se puede mirar en /api/admin/payments/{id}/receipt.
 */
public record PendingRefund(UUID orderId, String orderCode, OrderStatus status, CancelReason cancelReason,
        BigDecimal totalAmount, boolean confirmed, String deunaReference, boolean hasReceipt, String customerName,
        String customerEmail, OffsetDateTime closedAt) {

    static PendingRefund of(AdminPendingRefundsView v) {
        return new PendingRefund(v.getOrderId(), v.getOrderCode(), v.getStatus(), v.getCancelReason(),
                v.getTotalAmount(), v.getDeunaReference() != null, v.getDeunaReference(),
                v.getReceiptImageUrl() != null, v.getCustomerName(), v.getCustomerEmail(), v.getClosedAt());
    }
}
