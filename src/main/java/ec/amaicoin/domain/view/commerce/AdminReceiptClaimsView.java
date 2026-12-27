package ec.amaicoin.domain.view.commerce;

import ec.amaicoin.domain.enums.CancelReason;
import ec.amaicoin.domain.enums.ReceiptClaimStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Panel de reclamos del ADMIN: comprobantes rechazados que el cliente pide revisar otra vez, con la captura ya
 * subida, lo que explica, quién lo rechazó y cuántos falsos sostienen su suspensión. Primero los abiertos. Se
 * responde con {@code fn_resolve_receipt_claim}.
 */
@Entity
@Immutable
@Table(name = "vw_admin_receipt_claims")
public class AdminReceiptClaimsView {

    @Id
    @Column(name = "claim_id")
    private UUID claimId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "status")
    private ReceiptClaimStatus status;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @Column(name = "hours_waiting")
    private Integer hoursWaiting;

    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "order_code")
    private String orderCode;

    @Column(name = "ordered_at")
    private OffsetDateTime orderedAt;

    @Column(name = "total_amount")
    private BigDecimal totalAmount;

    @Column(name = "receipt_image_url")
    private String receiptImageUrl;

    @Column(name = "customer_name")
    private String customerName;

    @Column(name = "customer_email")
    private String customerEmail;

    @Column(name = "claimed_reference")
    private String claimedReference;

    @Column(name = "message")
    private String message;

    @Column(name = "was_fake")
    private Boolean wasFake;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "cancel_reason")
    private CancelReason cancelReason;

    @Column(name = "rejected_at")
    private OffsetDateTime rejectedAt;

    @Column(name = "rejected_by_name")
    private String rejectedByName;

    @Column(name = "rejection_note")
    private String rejectionNote;

    @Column(name = "fake_receipts")
    private Integer fakeReceipts;

    @Column(name = "deuna_suspended_until")
    private OffsetDateTime deunaSuspendedUntil;

    @Column(name = "resolved_by_name")
    private String resolvedByName;

    @Column(name = "resolved_at")
    private OffsetDateTime resolvedAt;

    @Column(name = "answer")
    private String answer;

    @Column(name = "deuna_reference")
    private String deunaReference;

    @Column(name = "refunded_at")
    private OffsetDateTime refundedAt;

    /** Lo usa Hibernate. */
    protected AdminReceiptClaimsView() {
    }

    public UUID getClaimId() {
        return claimId;
    }

    public ReceiptClaimStatus getStatus() {
        return status;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public Integer getHoursWaiting() {
        return hoursWaiting;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public String getOrderCode() {
        return orderCode;
    }

    public OffsetDateTime getOrderedAt() {
        return orderedAt;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public String getReceiptImageUrl() {
        return receiptImageUrl;
    }

    public String getCustomerName() {
        return customerName;
    }

    public String getCustomerEmail() {
        return customerEmail;
    }

    public String getClaimedReference() {
        return claimedReference;
    }

    public String getMessage() {
        return message;
    }

    public Boolean isWasFake() {
        return wasFake;
    }

    public CancelReason getCancelReason() {
        return cancelReason;
    }

    public OffsetDateTime getRejectedAt() {
        return rejectedAt;
    }

    public String getRejectedByName() {
        return rejectedByName;
    }

    public String getRejectionNote() {
        return rejectionNote;
    }

    public Integer getFakeReceipts() {
        return fakeReceipts;
    }

    public OffsetDateTime getDeunaSuspendedUntil() {
        return deunaSuspendedUntil;
    }

    public String getResolvedByName() {
        return resolvedByName;
    }

    public OffsetDateTime getResolvedAt() {
        return resolvedAt;
    }

    public String getAnswer() {
        return answer;
    }

    public String getDeunaReference() {
        return deunaReference;
    }

    public OffsetDateTime getRefundedAt() {
        return refundedAt;
    }
}
