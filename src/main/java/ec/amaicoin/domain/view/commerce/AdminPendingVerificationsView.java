package ec.amaicoin.domain.view.commerce;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/** ADMIN: comprobantes DeUna por validar, los más antiguos primero. */
@Entity
@Immutable
@Table(name = "vw_admin_pending_verifications")
public class AdminPendingVerificationsView {

    @Id
    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "order_code")
    private String orderCode;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @Column(name = "minutes_waiting")
    private Integer minutesWaiting;

    @Column(name = "service_date")
    private LocalDate serviceDate;

    @Column(name = "slot_name")
    private String slotName;

    @Column(name = "end_time")
    private LocalTime endTime;

    @Column(name = "customer_name")
    private String customerName;

    @Column(name = "total_amount")
    private BigDecimal totalAmount;

    @Column(name = "receipt_image_url")
    private String receiptImageUrl;

    @Column(name = "receipt_sha256")
    private String receiptSha256;

    @Column(name = "verify_before")
    private OffsetDateTime verifyBefore;

    @Column(name = "previous_fakes")
    private Integer previousFakes;

    @Column(name = "receipt_sent_at")
    private OffsetDateTime receiptSentAt;

    @Column(name = "claimed_reference")
    private String claimedReference;

    @Column(name = "reference_repeated")
    private Boolean referenceRepeated;

    /** Lo usa Hibernate. */
    protected AdminPendingVerificationsView() {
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

    public Integer getMinutesWaiting() {
        return minutesWaiting;
    }

    public LocalDate getServiceDate() {
        return serviceDate;
    }

    public String getSlotName() {
        return slotName;
    }

    public LocalTime getEndTime() {
        return endTime;
    }

    public String getCustomerName() {
        return customerName;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public String getReceiptImageUrl() {
        return receiptImageUrl;
    }

    public String getReceiptSha256() {
        return receiptSha256;
    }

    public OffsetDateTime getVerifyBefore() {
        return verifyBefore;
    }

    public Integer getPreviousFakes() {
        return previousFakes;
    }

    public OffsetDateTime getReceiptSentAt() {
        return receiptSentAt;
    }

    public String getClaimedReference() {
        return claimedReference;
    }

    public Boolean isReferenceRepeated() {
        return referenceRepeated;
    }
}
