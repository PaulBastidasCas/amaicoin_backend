package ec.amaicoin.domain.entity.gamification;

import ec.amaicoin.domain.enums.ProductType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Códigos impresos (O2O) que entregan bienes digitales o TiendaCoin. Solo los ve el ADMIN. API
 * {@code fn_generate_physical_codes}; JPA solo {@code is_active} y {@code expires_at}.
 */
@Entity
@DynamicUpdate
@Table(name = "physical_codes")
public class PhysicalCode {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "code", insertable = false, updatable = false)
    private String code;

    @Column(name = "reward_product_id", insertable = false, updatable = false)
    private UUID rewardProductId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "reward_product_type", insertable = false, updatable = false)
    private ProductType rewardProductType;

    @Column(name = "reward_quantity", insertable = false, updatable = false)
    private int rewardQuantity;

    @Column(name = "reward_store_coin", insertable = false, updatable = false)
    private BigDecimal rewardStoreCoin;

    @Column(name = "max_redemptions", insertable = false, updatable = false)
    private int maxRedemptions;

    @Column(name = "redemptions_count", insertable = false, updatable = false)
    private int redemptionsCount;

    @Column(name = "is_active", insertable = false)
    private boolean isActive;

    @Column(name = "expires_at", insertable = false)
    private OffsetDateTime expiresAt;

    @Column(name = "created_by", insertable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private OffsetDateTime updatedAt;

    /** Lo usa Hibernate. */
    protected PhysicalCode() {
    }

    public void setActive(boolean active) {
        this.isActive = active;
    }

    public void setExpiresAt(OffsetDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }

    public UUID getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public UUID getRewardProductId() {
        return rewardProductId;
    }

    public ProductType getRewardProductType() {
        return rewardProductType;
    }

    public int getRewardQuantity() {
        return rewardQuantity;
    }

    public BigDecimal getRewardStoreCoin() {
        return rewardStoreCoin;
    }

    public int getMaxRedemptions() {
        return maxRedemptions;
    }

    public int getRedemptionsCount() {
        return redemptionsCount;
    }

    public boolean isActive() {
        return isActive;
    }

    public OffsetDateTime getExpiresAt() {
        return expiresAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
