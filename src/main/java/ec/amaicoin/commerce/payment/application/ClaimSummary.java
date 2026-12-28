package ec.amaicoin.commerce.payment.application;

import ec.amaicoin.domain.enums.CancelReason;
import ec.amaicoin.domain.enums.ReceiptClaimStatus;
import ec.amaicoin.domain.view.commerce.AdminReceiptClaimsView;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Un reclamo como lo ve el administrador: lo que dice el cliente, quién rechazó el comprobante y qué se respondió. */
public record ClaimSummary(UUID claimId, ReceiptClaimStatus status, OffsetDateTime createdAt, Integer hoursWaiting,
        UUID orderId, String orderCode, OffsetDateTime orderedAt, BigDecimal totalAmount, String customerName,
        String customerEmail, String claimedReference, String message, Boolean wasFake, CancelReason cancelReason,
        OffsetDateTime rejectedAt, String rejectedByName, String rejectionNote, Integer fakeReceipts,
        OffsetDateTime deunaSuspendedUntil, String resolvedByName, OffsetDateTime resolvedAt, String answer,
        String deunaReference, OffsetDateTime refundedAt) {

    static ClaimSummary of(AdminReceiptClaimsView v) {
        return new ClaimSummary(v.getClaimId(), v.getStatus(), v.getCreatedAt(), v.getHoursWaiting(), v.getOrderId(),
                v.getOrderCode(), v.getOrderedAt(), v.getTotalAmount(), v.getCustomerName(), v.getCustomerEmail(),
                v.getClaimedReference(), v.getMessage(), v.isWasFake(), v.getCancelReason(), v.getRejectedAt(),
                v.getRejectedByName(), v.getRejectionNote(), v.getFakeReceipts(), v.getDeunaSuspendedUntil(),
                v.getResolvedByName(), v.getResolvedAt(), v.getAnswer(), v.getDeunaReference(), v.getRefundedAt());
    }
}
