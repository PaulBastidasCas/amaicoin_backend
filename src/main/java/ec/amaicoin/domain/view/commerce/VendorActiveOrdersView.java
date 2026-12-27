package ec.amaicoin.domain.view.commerce;

import ec.amaicoin.domain.enums.OrderStatus;
import ec.amaicoin.domain.enums.PaymentMethod;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Vendedor: lo que hoy se retira en sus carritos y lo pagado de otros turnos de la escuela, con la cédula
 * enmascarada.
 */
@Entity
@Immutable
@Table(name = "vw_vendor_active_orders")
public class VendorActiveOrdersView {

    @Id
    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "order_code")
    private String orderCode;

    @Column(name = "cart_id")
    private UUID cartId;

    @Column(name = "schedule_id")
    private UUID scheduleId;

    @Column(name = "service_date")
    private LocalDate serviceDate;

    @Column(name = "customer_name")
    private String customerName;

    @Column(name = "customer_cedula_masked")
    private String customerCedulaMasked;

    @Column(name = "customer_type")
    private String customerType;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "payment_method")
    private PaymentMethod paymentMethod;

    @Column(name = "payment_label")
    private String paymentLabel;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "status")
    private OrderStatus status;

    @Column(name = "total_amount")
    private BigDecimal totalAmount;

    @Column(name = "total_coins")
    private BigDecimal totalCoins;

    @Column(name = "amount_to_collect")
    private BigDecimal amountToCollect;

    @Column(name = "location_name")
    private String locationName;

    @Column(name = "cart_name")
    private String cartName;

    @Column(name = "slot_name")
    private String slotName;

    @Column(name = "start_time")
    private LocalTime startTime;

    @Column(name = "end_time")
    private LocalTime endTime;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @Column(name = "pickup_until")
    private OffsetDateTime pickupUntil;

    @Column(name = "carried_over")
    private Boolean carriedOver;

    @Column(name = "digital_only")
    private Boolean digitalOnly;

    @Column(name = "items_summary")
    private String itemsSummary;

    /** Lo usa Hibernate. */
    protected VendorActiveOrdersView() {
    }

    public UUID getOrderId() {
        return orderId;
    }

    public String getOrderCode() {
        return orderCode;
    }

    public UUID getCartId() {
        return cartId;
    }

    public UUID getScheduleId() {
        return scheduleId;
    }

    public LocalDate getServiceDate() {
        return serviceDate;
    }

    public String getCustomerName() {
        return customerName;
    }

    public String getCustomerCedulaMasked() {
        return customerCedulaMasked;
    }

    public String getCustomerType() {
        return customerType;
    }

    public PaymentMethod getPaymentMethod() {
        return paymentMethod;
    }

    public String getPaymentLabel() {
        return paymentLabel;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public BigDecimal getTotalCoins() {
        return totalCoins;
    }

    public BigDecimal getAmountToCollect() {
        return amountToCollect;
    }

    public String getLocationName() {
        return locationName;
    }

    public String getCartName() {
        return cartName;
    }

    public String getSlotName() {
        return slotName;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public LocalTime getEndTime() {
        return endTime;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getPickupUntil() {
        return pickupUntil;
    }

    public Boolean isCarriedOver() {
        return carriedOver;
    }

    public Boolean isDigitalOnly() {
        return digitalOnly;
    }

    public String getItemsSummary() {
        return itemsSummary;
    }
}
