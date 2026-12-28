package ec.amaicoin.commerce.payment.application;

import ec.amaicoin.domain.enums.ReceiptClaimStatus;
import ec.amaicoin.domain.enums.RefundMethod;
import ec.amaicoin.domain.view.commerce.UserRejectedReceiptsView;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Un comprobante rechazado, como lo ve quien pagó. Con {@code claimUntil} todavía puede reclamar. */
public record RejectedReceipt(UUID orderId, String orderCode, BigDecimal totalAmount, OffsetDateTime rejectedAt,
        OffsetDateTime claimUntil, ReceiptClaimStatus claimStatus, OffsetDateTime claimedAt, String answer,
        OffsetDateTime resolvedAt, OffsetDateTime refundedAt, RefundMethod refundMethod, String refundReference) {

    static RejectedReceipt of(UserRejectedReceiptsView v) {
        return new RejectedReceipt(v.getOrderId(), v.getOrderCode(), v.getTotalAmount(), v.getRejectedAt(),
                v.getClaimUntil(), v.getClaimStatus(), v.getClaimedAt(), v.getAnswer(), v.getResolvedAt(),
                v.getRefundedAt(), v.getRefundMethod(), v.getRefundReference());
    }
}
