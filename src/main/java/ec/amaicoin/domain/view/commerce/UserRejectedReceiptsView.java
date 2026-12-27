package ec.amaicoin.domain.view.commerce;

import ec.amaicoin.domain.enums.ReceiptClaimStatus;
import ec.amaicoin.domain.enums.RefundMethod;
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
 * Comprobantes rechazados del estudiante: hasta cuándo puede reclamar cada uno, en qué va su reclamo, la respuesta
 * y si ya le devolvieron el dinero.
 */
@Entity
@Immutable
@Table(name = "vw_user_rejected_receipts")
public class UserRejectedReceiptsView {

    @Column(name = "user_id")
    private UUID userId;

    @Id
    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "order_code")
    private String orderCode;

    @Column(name = "total_amount")
    private BigDecimal totalAmount;

    @Column(name = "receipt_image_url")
    private String receiptImageUrl;

    @Column(name = "rejected_at")
    private OffsetDateTime rejectedAt;

    @Column(name = "receipt_is_fake")
    private Boolean receiptIsFake;

    @Column(name = "claim_until")
    private OffsetDateTime claimUntil;

    @Column(name = "claim_id")
    private UUID claimId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "claim_status")
    private ReceiptClaimStatus claimStatus;

    @Column(name = "claimed_at")
    private OffsetDateTime claimedAt;

    @Column(name = "answer")
    private String answer;

    @Column(name = "resolved_at")
    private OffsetDateTime resolvedAt;

    @Column(name = "refunded_at")
    private OffsetDateTime refundedAt;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "refund_method")
    private RefundMethod refundMethod;

    @Column(name = "refund_reference")
    private String refundReference;

    /** Lo usa Hibernate. */
    protected UserRejectedReceiptsView() {
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public String getOrderCode() {
        return orderCode;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public String getReceiptImageUrl() {
        return receiptImageUrl;
    }

    public OffsetDateTime getRejectedAt() {
        return rejectedAt;
    }

    public Boolean isReceiptIsFake() {
        return receiptIsFake;
    }

    public OffsetDateTime getClaimUntil() {
        return claimUntil;
    }

    public UUID getClaimId() {
        return claimId;
    }

    public ReceiptClaimStatus getClaimStatus() {
        return claimStatus;
    }

    public OffsetDateTime getClaimedAt() {
        return claimedAt;
    }

    public String getAnswer() {
        return answer;
    }

    public OffsetDateTime getResolvedAt() {
        return resolvedAt;
    }

    public OffsetDateTime getRefundedAt() {
        return refundedAt;
    }

    public RefundMethod getRefundMethod() {
        return refundMethod;
    }

    public String getRefundReference() {
        return refundReference;
    }
}
