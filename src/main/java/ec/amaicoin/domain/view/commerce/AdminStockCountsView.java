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

/** ADMIN: lo contado en cada cierre de caja frente a lo que debía haber. */
@Entity
@Immutable
@Table(name = "vw_admin_stock_counts")
public class AdminStockCountsView {

    @Id
    @Column(name = "count_id")
    private UUID countId;

    @Column(name = "cash_session_id")
    private UUID cashSessionId;

    @Column(name = "business_date")
    private LocalDate businessDate;

    @Column(name = "cart_id")
    private UUID cartId;

    @Column(name = "cart_name")
    private String cartName;

    @Column(name = "location_name")
    private String locationName;

    @Column(name = "slot_name")
    private String slotName;

    @Column(name = "product_id")
    private UUID productId;

    @Column(name = "product_name")
    private String productName;

    @Column(name = "expected_units")
    private Integer expectedUnits;

    @Column(name = "counted_units")
    private Integer countedUnits;

    @Column(name = "difference")
    private Integer difference;

    @Column(name = "difference_amount")
    private BigDecimal differenceAmount;

    @Column(name = "stock_now")
    private Integer stockNow;

    @Column(name = "counted_by_name")
    private String countedByName;

    @Column(name = "counted_at")
    private OffsetDateTime countedAt;

    /** Lo usa Hibernate. */
    protected AdminStockCountsView() {
    }

    public UUID getCountId() {
        return countId;
    }

    public UUID getCashSessionId() {
        return cashSessionId;
    }

    public LocalDate getBusinessDate() {
        return businessDate;
    }

    public UUID getCartId() {
        return cartId;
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

    public UUID getProductId() {
        return productId;
    }

    public String getProductName() {
        return productName;
    }

    public Integer getExpectedUnits() {
        return expectedUnits;
    }

    public Integer getCountedUnits() {
        return countedUnits;
    }

    public Integer getDifference() {
        return difference;
    }

    public BigDecimal getDifferenceAmount() {
        return differenceAmount;
    }

    public Integer getStockNow() {
        return stockNow;
    }

    public String getCountedByName() {
        return countedByName;
    }

    public OffsetDateTime getCountedAt() {
        return countedAt;
    }
}
