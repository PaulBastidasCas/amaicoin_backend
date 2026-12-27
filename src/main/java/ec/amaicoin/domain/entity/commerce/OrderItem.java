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
 * Líneas del pedido con copias históricas (nombre, precio, puntos, cantidades, costo). API {@code fn_create_order},
 * {@code fn_add_order_item} y {@code fn_remove_order_item}.
 */
@Entity
@Immutable
@Table(name = "order_items")
public class OrderItem {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "product_id")
    private UUID productId;

    @Column(name = "product_name")
    private String productName;

    @Column(name = "quantity")
    private int quantity;

    @Column(name = "unit_price")
    private BigDecimal unitPrice;

    @Column(name = "unit_coins")
    private BigDecimal unitCoins;

    @Column(name = "line_total")
    private BigDecimal lineTotal;

    @Column(name = "is_free_reward")
    private boolean isFreeReward;

    @Column(name = "reward_id")
    private UUID rewardId;

    @Column(name = "promotion_id")
    private UUID promotionId;

    @Column(name = "points_each")
    private int pointsEach;

    @Column(name = "reward_amount_each")
    private Integer rewardAmountEach;

    @Column(name = "unit_cost")
    private BigDecimal unitCost;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    /** Lo usa Hibernate. */
    protected OrderItem() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public UUID getProductId() {
        return productId;
    }

    public String getProductName() {
        return productName;
    }

    public int getQuantity() {
        return quantity;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public BigDecimal getUnitCoins() {
        return unitCoins;
    }

    public BigDecimal getLineTotal() {
        return lineTotal;
    }

    public boolean isFreeReward() {
        return isFreeReward;
    }

    public UUID getRewardId() {
        return rewardId;
    }

    public UUID getPromotionId() {
        return promotionId;
    }

    public int getPointsEach() {
        return pointsEach;
    }

    public Integer getRewardAmountEach() {
        return rewardAmountEach;
    }

    public BigDecimal getUnitCost() {
        return unitCost;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
