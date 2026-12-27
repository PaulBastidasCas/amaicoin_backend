package ec.amaicoin.domain.entity.commerce;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * Ventas en el carrito sin pedido, producto por producto: bajan el stock y cuadran la caja. API
 * {@code fn_register_direct_sale} y {@code fn_void_direct_sale}.
 */
@Entity
@Immutable
@Table(name = "direct_sales")
public class DirectSale {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "cash_session_id")
    private UUID cashSessionId;

    @Column(name = "product_id")
    private UUID productId;

    @Column(name = "quantity")
    private int quantity;

    @Column(name = "unit_price")
    private BigDecimal unitPrice;

    @Column(name = "unit_cost")
    private BigDecimal unitCost;

    @Column(name = "line_total")
    private BigDecimal lineTotal;

    @Column(name = "request_key")
    private String requestKey;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @Column(name = "voided_by")
    private UUID voidedBy;

    @Column(name = "voided_at")
    private OffsetDateTime voidedAt;

    @Column(name = "void_note")
    private String voidNote;

    /** Lo usa Hibernate. */
    protected DirectSale() {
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

    public int getQuantity() {
        return quantity;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public BigDecimal getUnitCost() {
        return unitCost;
    }

    public BigDecimal getLineTotal() {
        return lineTotal;
    }

    public String getRequestKey() {
        return requestKey;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public UUID getVoidedBy() {
        return voidedBy;
    }

    public OffsetDateTime getVoidedAt() {
        return voidedAt;
    }

    public String getVoidNote() {
        return voidNote;
    }
}
