package ec.amaicoin.domain.entity.commerce;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/** Lo que se contó de un producto al cerrar una caja. Inmutable y solo para el ADMIN. API {@code fn_close_cash_session}. */
@Entity
@Immutable
@Table(name = "stock_counts")
public class StockCount {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "cash_session_id")
    private UUID cashSessionId;

    @Column(name = "product_id")
    private UUID productId;

    @Column(name = "expected_units")
    private int expectedUnits;

    @Column(name = "counted_units")
    private int countedUnits;

    @Column(name = "difference")
    private Integer difference;

    @Column(name = "unit_price")
    private BigDecimal unitPrice;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    /** Lo usa Hibernate. */
    protected StockCount() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getCashSessionId() {
        return cashSessionId;
    }

    public UUID getProductId() {
        return productId;
    }

    public int getExpectedUnits() {
        return expectedUnits;
    }

    public int getCountedUnits() {
        return countedUnits;
    }

    public Integer getDifference() {
        return difference;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
