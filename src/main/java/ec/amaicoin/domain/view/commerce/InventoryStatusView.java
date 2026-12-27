package ec.amaicoin.domain.view.commerce;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * Personal: stock por carrito con alerta de reposición.
 * <p>La vista no tiene una clave de una columna y el identificador es nominal: leída como entidad, Hibernate
 * repetiría filas. Se lee como {@link InventoryStatusRow}.
 */
@Entity
@Immutable
@Table(name = "vw_inventory_status")
public class InventoryStatusView {

    @Column(name = "cart_id")
    private UUID cartId;

    @Column(name = "cart_name")
    private String cartName;

    @Id
    @Column(name = "product_id")
    private UUID productId;

    @Column(name = "product_name")
    private String productName;

    @Column(name = "stock")
    private Integer stock;

    @Column(name = "min_stock")
    private Integer minStock;

    @Column(name = "needs_restock")
    private Boolean needsRestock;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    /** Lo usa Hibernate. */
    protected InventoryStatusView() {
    }

    public UUID getCartId() {
        return cartId;
    }

    public String getCartName() {
        return cartName;
    }

    public UUID getProductId() {
        return productId;
    }

    public String getProductName() {
        return productName;
    }

    public Integer getStock() {
        return stock;
    }

    public Integer getMinStock() {
        return minStock;
    }

    public Boolean isNeedsRestock() {
        return needsRestock;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
