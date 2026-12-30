package ec.amaicoin.domain.view.commerce;

import ec.amaicoin.domain.enums.CancelReason;
import ec.amaicoin.domain.enums.OrderStatus;
import ec.amaicoin.domain.enums.PaymentMethod;
import ec.amaicoin.domain.enums.ReceiptClaimStatus;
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

/** ADMIN: auditoría completa de pedidos con quién validó, despachó, anuló o reembolsó. */
@Entity
@Immutable
@Table(name = "vw_admin_orders_audit")
public class AdminOrdersAuditView {

    @Id
    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "order_code")
    private String orderCode;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @Column(name = "service_date")
    private LocalDate serviceDate;

    @Column(name = "customer_type")
    private String customerType;

    @Column(name = "customer_name")
    private String customerName;

    @Column(name = "customer_cedula")
    private String customerCedula;

    @Column(name = "cart_name")
    private String cartName;

    @Column(name = "location_name")
    private String locationName;

    @Column(name = "slot_name")
    private String slotName;

    @Column(name = "total_amount")
    private BigDecimal totalAmount;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "payment_method")
    private PaymentMethod paymentMethod;

    @Column(name = "store_coin_paid")
    private BigDecimal storeCoinPaid;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "status")
    private OrderStatus status;

    @Column(name = "receipt_image_url")
    private String receiptImageUrl;

    @Column(name = "deuna_reference")
    private String deunaReference;

    @Column(name = "validated_by_name")
    private String validatedByName;

    @Column(name = "validated_at")
    private OffsetDateTime validatedAt;

    @Column(name = "dispatched_by_name")
    private String dispatchedByName;

    @Column(name = "dispatched_at")
    private OffsetDateTime dispatchedAt;

    @Column(name = "cancelled_by_name")
    private String cancelledByName;

    @Column(name = "cancelled_at")
    private OffsetDateTime cancelledAt;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "cancel_reason")
    private CancelReason cancelReason;

    @Column(name = "abandoned_at")
    private OffsetDateTime abandonedAt;

    @Column(name = "pickup_until")
    private OffsetDateTime pickupUntil;

    @Column(name = "dispatch_cart_name")
    private String dispatchCartName;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "refund_method")
    private RefundMethod refundMethod;

    @Column(name = "refunded_by_name")
    private String refundedByName;

    @Column(name = "refunded_at")
    private OffsetDateTime refundedAt;

    @Column(name = "refund_reference")
    private String refundReference;

    @Column(name = "payment_missing_at")
    private OffsetDateTime paymentMissingAt;

    @Column(name = "payment_missing_note")
    private String paymentMissingNote;

    @Column(name = "receipt_is_fake")
    private Boolean receiptIsFake;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "claim_status")
    private ReceiptClaimStatus claimStatus;

    @Column(name = "items_detail")
    private String itemsDetail;

    @Column(name = "late_cancelled_at")
    private OffsetDateTime lateCancelledAt;

    @Column(name = "validation_fixed_at")
    private OffsetDateTime validationFixedAt;

    /** Lo usa Hibernate. */
    protected AdminOrdersAuditView() {
    }

    public UUID getOrderId() {
        return orderId;
    }

    public String getOrderCode() {
        return orderCode;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDate getServiceDate() {
        return serviceDate;
    }

    public String getCustomerType() {
        return customerType;
    }

    public String getCustomerName() {
        return customerName;
    }

    public String getCustomerCedula() {
        return customerCedula;
    }

    public String getCartName() {
        return cartName;
    }

    public String getLocationName() {
        return locationName;
    }

    public String getSlotName() {
        return slotName;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public PaymentMethod getPaymentMethod() {
        return paymentMethod;
    }

    public BigDecimal getStoreCoinPaid() {
        return storeCoinPaid;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public String getReceiptImageUrl() {
        return receiptImageUrl;
    }

    public String getDeunaReference() {
        return deunaReference;
    }

    public String getValidatedByName() {
        return validatedByName;
    }

    public OffsetDateTime getValidatedAt() {
        return validatedAt;
    }

    public String getDispatchedByName() {
        return dispatchedByName;
    }

    public OffsetDateTime getDispatchedAt() {
        return dispatchedAt;
    }

    public String getCancelledByName() {
        return cancelledByName;
    }

    public OffsetDateTime getCancelledAt() {
        return cancelledAt;
    }

    public CancelReason getCancelReason() {
        return cancelReason;
    }

    public OffsetDateTime getAbandonedAt() {
        return abandonedAt;
    }

    public OffsetDateTime getPickupUntil() {
        return pickupUntil;
    }

    public String getDispatchCartName() {
        return dispatchCartName;
    }

    public RefundMethod getRefundMethod() {
        return refundMethod;
    }

    public String getRefundedByName() {
        return refundedByName;
    }

    public OffsetDateTime getRefundedAt() {
        return refundedAt;
    }

    public String getRefundReference() {
        return refundReference;
    }

    public OffsetDateTime getPaymentMissingAt() {
        return paymentMissingAt;
    }

    public String getPaymentMissingNote() {
        return paymentMissingNote;
    }

    public Boolean isReceiptIsFake() {
        return receiptIsFake;
    }

    public ReceiptClaimStatus getClaimStatus() {
        return claimStatus;
    }

    public OffsetDateTime getLateCancelledAt() {
        return lateCancelledAt;
    }

    public OffsetDateTime getValidationFixedAt() {
        return validationFixedAt;
    }

    public String getItemsDetail() {
        return itemsDetail;
    }
}
