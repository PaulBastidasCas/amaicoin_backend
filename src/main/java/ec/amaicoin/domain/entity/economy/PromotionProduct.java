package ec.amaicoin.domain.entity.economy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.UuidGenerator;

/** Productos de cada promoción con precio en TiendaCoin y cupos. Escritura: JPA (ADMIN). */
@Entity
@DynamicUpdate
@Table(name = "promotion_products")
public class PromotionProduct {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(name = "id")
    private UUID id;

    @Column(name = "promotion_id", updatable = false)
    private UUID promotionId;

    @Column(name = "product_id", updatable = false)
    private UUID productId;

    @Column(name = "coin_price")
    private BigDecimal coinPrice;

    @Column(name = "max_units_per_user")
    private Integer maxUnitsPerUser;

    @Column(name = "max_units_total")
    private Integer maxUnitsTotal;

    /** Lo usa Hibernate. */
    protected PromotionProduct() {
    }

    public PromotionProduct(UUID promotionId, UUID productId, BigDecimal coinPrice) {
        this.promotionId = promotionId;
        this.productId = productId;
        this.coinPrice = coinPrice;
    }

    public void setCoinPrice(BigDecimal coinPrice) {
        this.coinPrice = coinPrice;
    }

    public void setMaxUnitsPerUser(Integer maxUnitsPerUser) {
        this.maxUnitsPerUser = maxUnitsPerUser;
    }

    public void setMaxUnitsTotal(Integer maxUnitsTotal) {
        this.maxUnitsTotal = maxUnitsTotal;
    }

    public UUID getId() {
        return id;
    }

    public UUID getPromotionId() {
        return promotionId;
    }

    public UUID getProductId() {
        return productId;
    }

    public BigDecimal getCoinPrice() {
        return coinPrice;
    }

    public Integer getMaxUnitsPerUser() {
        return maxUnitsPerUser;
    }

    public Integer getMaxUnitsTotal() {
        return maxUnitsTotal;
    }
}
