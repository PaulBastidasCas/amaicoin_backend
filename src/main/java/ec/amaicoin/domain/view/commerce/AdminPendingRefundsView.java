package ec.amaicoin.domain.view.commerce;

import ec.amaicoin.domain.enums.CancelReason;
import ec.amaicoin.domain.enums.OrderStatus;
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

/** ADMIN: dinero DeUna que llegó o pudo llegar y no terminó en entrega. */
@Entity
@Immutable
@Table(name = "vw_admin_pending_refunds")
public class AdminPendingRefundsView {

    @Id
    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "order_code")
    private String orderCode;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "status")
    private OrderStatus status;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "cancel_reason")
    private CancelReason cancelReason;

    @Column(name = "total_amount")
    private BigDecimal totalAmount;

    @Column(name = "deuna_reference")
    private String deunaReference;

    @Column(name = "receipt_image_url")
    private String receiptImageUrl;

    @Column(name = "customer_name")
    private String customerName;

    @Column(name = "customer_email")
    private String customerEmail;

    @Column(name = "refund_check")
    private String refundCheck;

    @Column(name = "closed_at")
    private OffsetDateTime closedAt;

    @Column(name = "claimed_reference")
    private String claimedReference;

    @Column(name = "receipt_was_late")
    private Boolean receiptWasLate;

    @Column(name = "reference_repeated")
    private Boolean referenceRepeated;

    /** Lo usa Hibernate. */
    protected AdminPendingRefundsView() {
    }

    public UUID getOrderId() {
        return orderId;
    }

    public String getOrderCode() {
        return orderCode;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public CancelReason getCancelReason() {
        return cancelReason;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public String getDeunaReference() {
        return deunaReference;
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

    public String getRefundCheck() {
        return refundCheck;
    }

    public OffsetDateTime getClosedAt() {
        return closedAt;
    }

    public String getClaimedReference() {
        return claimedReference;
    }

    public Boolean isReceiptWasLate() {
        return receiptWasLate;
    }

    public Boolean isReferenceRepeated() {
        return referenceRepeated;
    }
}
