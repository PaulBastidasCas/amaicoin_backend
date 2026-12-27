package ec.amaicoin.domain.view.commerce;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/** ADMIN: pedidos pagados por DeUna que nadie retiró dentro del plazo; el producto sigue guardado. */
@Entity
@Immutable
@Table(name = "vw_admin_unclaimed_orders")
public class AdminUnclaimedOrdersView {

    @Id
    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "order_code")
    private String orderCode;

    @Column(name = "customer_name")
    private String customerName;

    @Column(name = "customer_email")
    private String customerEmail;

    @Column(name = "location_name")
    private String locationName;

    @Column(name = "cart_name")
    private String cartName;

    @Column(name = "service_date")
    private LocalDate serviceDate;

    @Column(name = "pickup_until")
    private OffsetDateTime pickupUntil;

    @Column(name = "days_overdue")
    private Integer daysOverdue;

    @Column(name = "total_amount")
    private BigDecimal totalAmount;

    @Column(name = "deuna_reference")
    private String deunaReference;

    @Column(name = "items_summary")
    private String itemsSummary;

    /** Lo usa Hibernate. */
    protected AdminUnclaimedOrdersView() {
    }

    public UUID getOrderId() {
        return orderId;
    }

    public String getOrderCode() {
        return orderCode;
    }

    public String getCustomerName() {
        return customerName;
    }

    public String getCustomerEmail() {
        return customerEmail;
    }

    public String getLocationName() {
        return locationName;
    }

    public String getCartName() {
        return cartName;
    }

    public LocalDate getServiceDate() {
        return serviceDate;
    }

    public OffsetDateTime getPickupUntil() {
        return pickupUntil;
    }

    public Integer getDaysOverdue() {
        return daysOverdue;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public String getDeunaReference() {
        return deunaReference;
    }

    public String getItemsSummary() {
        return itemsSummary;
    }
}
