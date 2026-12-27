package ec.amaicoin.domain.entity.commerce;

import ec.amaicoin.domain.enums.ProductType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * Stock por carrito (caché de {@code inventory_movements}). Escritura: JPA solo {@code min_stock} (ADMIN,
 * auditado); el stock cambia con {@code fn_inventory_adjust} y los pedidos.
 */
@Entity
@DynamicUpdate
@Table(name = "cart_inventory")
public class CartInventory {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(name = "id")
    private UUID id;

    @Column(name = "cart_id", updatable = false)
    private UUID cartId;

    @Column(name = "product_id", updatable = false)
    private UUID productId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "product_type", insertable = false, updatable = false)
    private ProductType productType;

    @Column(name = "stock", insertable = false, updatable = false)
    private int stock;

    @Column(name = "min_stock")
    private int minStock;

    @Version
    @Column(name = "version")
    private long version;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private OffsetDateTime updatedAt;

    /** Lo usa Hibernate. */
    protected CartInventory() {
    }

    /** Empieza sin existencias: se reponen con {@code fn_inventory_adjust}. */
    public CartInventory(UUID cartId, UUID productId, int minStock) {
        this.cartId = cartId;
        this.productId = productId;
        this.minStock = minStock;
    }

    public void setMinStock(int minStock) {
        this.minStock = minStock;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCartId() {
        return cartId;
    }

    public UUID getProductId() {
        return productId;
    }

    public ProductType getProductType() {
        return productType;
    }

    public int getStock() {
        return stock;
    }

    public int getMinStock() {
        return minStock;
    }

    public long getVersion() {
        return version;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
