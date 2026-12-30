package ec.amaicoin.commerce.report.application;

import ec.amaicoin.domain.enums.CancelReason;
import ec.amaicoin.domain.enums.OrderStatus;
import ec.amaicoin.domain.enums.PaymentMethod;
import ec.amaicoin.domain.enums.ReceiptClaimStatus;
import ec.amaicoin.domain.enums.RefundMethod;
import ec.amaicoin.domain.view.commerce.AdminOrdersAuditView;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Todo lo que pasó con un pedido y quién lo hizo. Lleva la cédula completa: es solo para el administrador. {@code lateCancelledAt}:
 * el estudiante lo anuló con el turno empezado, que cuenta como una falta.
 */
public record OrderAudit(UUID orderId, String orderCode, OffsetDateTime createdAt, LocalDate serviceDate,
        String customerType, String customerName, String customerCedula, String cartName, String locationName,
        String slotName, BigDecimal totalAmount, PaymentMethod paymentMethod, BigDecimal storeCoinPaid,
        OrderStatus status, String itemsDetail, OffsetDateTime pickupUntil, boolean hasReceipt, String deunaReference,
        String validatedByName, OffsetDateTime validatedAt, String dispatchedByName, OffsetDateTime dispatchedAt,
        String dispatchCartName, String cancelledByName, OffsetDateTime cancelledAt, CancelReason cancelReason,
        OffsetDateTime abandonedAt, RefundMethod refundMethod, String refundedByName, OffsetDateTime refundedAt,
        String refundReference, OffsetDateTime paymentMissingAt, String paymentMissingNote, Boolean receiptIsFake,
        ReceiptClaimStatus claimStatus, OffsetDateTime lateCancelledAt, OffsetDateTime validationFixedAt) {

    static OrderAudit of(AdminOrdersAuditView v) {
        return new OrderAudit(v.getOrderId(), v.getOrderCode(), v.getCreatedAt(), v.getServiceDate(),
                v.getCustomerType(), v.getCustomerName(), v.getCustomerCedula(), v.getCartName(), v.getLocationName(),
                v.getSlotName(), v.getTotalAmount(), v.getPaymentMethod(), v.getStoreCoinPaid(), v.getStatus(),
                v.getItemsDetail(), v.getPickupUntil(), v.getReceiptImageUrl() != null, v.getDeunaReference(),
                v.getValidatedByName(), v.getValidatedAt(), v.getDispatchedByName(), v.getDispatchedAt(),
                v.getDispatchCartName(), v.getCancelledByName(), v.getCancelledAt(), v.getCancelReason(),
                v.getAbandonedAt(), v.getRefundMethod(), v.getRefundedByName(), v.getRefundedAt(),
                v.getRefundReference(), v.getPaymentMissingAt(), v.getPaymentMissingNote(), v.isReceiptIsFake(),
                v.getClaimStatus(), v.getLateCancelledAt(), v.getValidationFixedAt());
    }
}
