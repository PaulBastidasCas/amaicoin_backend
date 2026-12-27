package ec.amaicoin.domain.entity.commerce;

import ec.amaicoin.domain.enums.InventoryReason;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Ledger del stock (reposición, reserva, liberación, venta directa, ajuste, merma). Solo inserción. API
 * {@code fn_inventory_adjust}, {@code fn_register_direct_sale} y triggers de pedidos.
 */
@Entity
@Immutable
@Table(name = "inventory_movements")
public class InventoryMovement {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "cart_id")
    private UUID cartId;

    @Column(name = "product_id")
    private UUID productId;

    @Column(name = "delta")
    private int delta;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "reason")
    private InventoryReason reason;

    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "direct_sale_id")
    private UUID directSaleId;

    @Column(name = "request_key")
    private String requestKey;

    @Column(name = "note")
    private String note;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    /** Lo usa Hibernate. */
    protected InventoryMovement() {
    }

    public Long getId() {
        return id;
    }

    public UUID getCartId() {
        return cartId;
    }

    public UUID getProductId() {
        return productId;
    }

    public int getDelta() {
        return delta;
    }

    public InventoryReason getReason() {
        return reason;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public UUID getDirectSaleId() {
        return directSaleId;
    }

    public String getRequestKey() {
        return requestKey;
    }

    public String getNote() {
        return note;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
