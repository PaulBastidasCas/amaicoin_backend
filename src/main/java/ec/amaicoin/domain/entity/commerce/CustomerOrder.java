package ec.amaicoin.domain.entity.commerce;

import ec.amaicoin.domain.enums.CancelReason;
import ec.amaicoin.domain.enums.OrderStatus;
import ec.amaicoin.domain.enums.PaymentMethod;
import ec.amaicoin.domain.enums.RefundMethod;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Pre-órdenes con método de pago, máquina de estados, auditoría y reembolso. Solo lectura para JPA: se crean y
 * cambian con {@code fn_create_order}, {@code fn_submit_deuna_receipt}, {@code fn_validate_deuna_payment},
 * {@code fn_dispatch_order}, {@code fn_cancel_order}, {@code fn_admin_extend_pickup}, {@code fn_register_refund} y
 * {@code fn_mark_payment_missing}.
 */
@Entity
@Immutable
@Table(name = "orders")
public class CustomerOrder {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "order_code")
    private String orderCode;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "cart_id")
    private UUID cartId;

    @Column(name = "location_id")
    private UUID locationId;

    @Column(name = "schedule_id")
    private UUID scheduleId;

    @Column(name = "service_date")
    private LocalDate serviceDate;

    @Column(name = "total_amount")
    private BigDecimal totalAmount;

    @Column(name = "total_coins")
    private BigDecimal totalCoins;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "payment_method")
    private PaymentMethod paymentMethod;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "status")
    private OrderStatus status;

    @Column(name = "receipt_image_url")
    private String receiptImageUrl;

    @Column(name = "receipt_purged_at")
    private OffsetDateTime receiptPurgedAt;

    @Column(name = "receipt_sha256")
    private String receiptSha256;

    @Column(name = "receipt_due_at")
    private OffsetDateTime receiptDueAt;

    @Column(name = "receipt_sent_at")
    private OffsetDateTime receiptSentAt;

    @Column(name = "receipt_retry_until")
    private OffsetDateTime receiptRetryUntil;

    @Column(name = "discarded_receipt_url")
    private String discardedReceiptUrl;

    @Column(name = "claimed_reference")
    private String claimedReference;

    @Column(name = "deuna_reference")
    private String deunaReference;

    @Column(name = "qr_token")
    private String qrToken;

    @Column(name = "pickup_code")
    private String pickupCode;

    @Column(name = "pickup_until")
    private OffsetDateTime pickupUntil;

    @Column(name = "free_cancel_until")
    private OffsetDateTime freeCancelUntil;

    @Column(name = "has_cancel_grace")
    private boolean hasCancelGrace;

    @Column(name = "grace_uses")
    private int graceUses;

    @Column(name = "dispatch_cart_id")
    private UUID dispatchCartId;

    @Column(name = "validated_by")
    private UUID validatedBy;

    @Column(name = "validated_at")
    private OffsetDateTime validatedAt;

    @Column(name = "validation_fixed_at")
    private OffsetDateTime validationFixedAt;

    @Column(name = "dispatched_by")
    private UUID dispatchedBy;

    @Column(name = "dispatched_at")
    private OffsetDateTime dispatchedAt;

    @Column(name = "cancelled_by")
    private UUID cancelledBy;

    @Column(name = "cancelled_at")
    private OffsetDateTime cancelledAt;

    @Column(name = "late_cancelled_at")
    private OffsetDateTime lateCancelledAt;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "cancel_reason")
    private CancelReason cancelReason;

    @Column(name = "abandoned_at")
    private OffsetDateTime abandonedAt;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "refund_method")
    private RefundMethod refundMethod;

    @Column(name = "refunded_by")
    private UUID refundedBy;

    @Column(name = "refunded_at")
    private OffsetDateTime refundedAt;

    @Column(name = "refund_reference")
    private String refundReference;

    @Column(name = "payment_missing_by")
    private UUID paymentMissingBy;

    @Column(name = "payment_missing_at")
    private OffsetDateTime paymentMissingAt;

    @Column(name = "payment_missing_note")
    private String paymentMissingNote;

    @Column(name = "receipt_is_fake")
    private boolean receiptIsFake;

    @Column(name = "request_key")
    private String requestKey;

    @Column(name = "member_at_order")
    private boolean memberAtOrder;

    @Column(name = "version")
    private long version;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    /** Lo usa Hibernate. */
    protected CustomerOrder() {
    }

    public UUID getId() {
        return id;
    }

    public String getOrderCode() {
        return orderCode;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getCartId() {
        return cartId;
    }

    public UUID getLocationId() {
        return locationId;
    }

    public UUID getScheduleId() {
        return scheduleId;
    }

    public LocalDate getServiceDate() {
        return serviceDate;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public BigDecimal getTotalCoins() {
        return totalCoins;
    }

    public PaymentMethod getPaymentMethod() {
        return paymentMethod;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public String getReceiptImageUrl() {
        return receiptImageUrl;
    }

    public OffsetDateTime getReceiptPurgedAt() {
        return receiptPurgedAt;
    }

    public String getReceiptSha256() {
        return receiptSha256;
    }

    public OffsetDateTime getReceiptDueAt() {
        return receiptDueAt;
    }

    public OffsetDateTime getReceiptSentAt() {
        return receiptSentAt;
    }

    public OffsetDateTime getReceiptRetryUntil() {
        return receiptRetryUntil;
    }

    public String getDiscardedReceiptUrl() {
        return discardedReceiptUrl;
    }

    public String getClaimedReference() {
        return claimedReference;
    }

    public String getDeunaReference() {
        return deunaReference;
    }

    public String getQrToken() {
        return qrToken;
    }

    public String getPickupCode() {
        return pickupCode;
    }

    public OffsetDateTime getPickupUntil() {
        return pickupUntil;
    }

    public OffsetDateTime getFreeCancelUntil() {
        return freeCancelUntil;
    }

    /** Si le tocan los minutos de gracia: no, si ese día el estudiante ya gastó los suyos. */
    public boolean hasCancelGrace() {
        return hasCancelGrace;
    }

    public int getGraceUses() {
        return graceUses;
    }

    public UUID getDispatchCartId() {
        return dispatchCartId;
    }

    public UUID getValidatedBy() {
        return validatedBy;
    }

    public OffsetDateTime getValidatedAt() {
        return validatedAt;
    }

    public OffsetDateTime getValidationFixedAt() {
        return validationFixedAt;
    }

    public UUID getDispatchedBy() {
        return dispatchedBy;
    }

    public OffsetDateTime getDispatchedAt() {
        return dispatchedAt;
    }

    public UUID getCancelledBy() {
        return cancelledBy;
    }

    public OffsetDateTime getCancelledAt() {
        return cancelledAt;
    }

    public OffsetDateTime getLateCancelledAt() {
        return lateCancelledAt;
    }

    public CancelReason getCancelReason() {
        return cancelReason;
    }

    public OffsetDateTime getAbandonedAt() {
        return abandonedAt;
    }

    public RefundMethod getRefundMethod() {
        return refundMethod;
    }

    public UUID getRefundedBy() {
        return refundedBy;
    }

    public OffsetDateTime getRefundedAt() {
        return refundedAt;
    }

    public String getRefundReference() {
        return refundReference;
    }

    public UUID getPaymentMissingBy() {
        return paymentMissingBy;
    }

    public OffsetDateTime getPaymentMissingAt() {
        return paymentMissingAt;
    }

    public String getPaymentMissingNote() {
        return paymentMissingNote;
    }

    public boolean isReceiptIsFake() {
        return receiptIsFake;
    }

    public String getRequestKey() {
        return requestKey;
    }

    public boolean isMemberAtOrder() {
        return memberAtOrder;
    }

    public long getVersion() {
        return version;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
