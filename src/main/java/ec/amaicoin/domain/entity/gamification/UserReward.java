package ec.amaicoin.domain.entity.gamification;

import ec.amaicoin.domain.enums.ProductType;
import ec.amaicoin.domain.enums.RewardSource;
import ec.amaicoin.domain.enums.RewardStatus;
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
 * Premios físicos ganados, por retirar en un pedido, con máquina de estados. Lo escriben solo funciones y triggers;
 * el ADMIN amplía su plazo con {@code fn_admin_extend_reward}.
 */
@Entity
@Immutable
@Table(name = "user_rewards")
public class UserReward {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "product_id")
    private UUID productId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "product_type")
    private ProductType productType;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "source")
    private RewardSource source;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "status")
    private RewardStatus status;

    @Column(name = "grant_key")
    private String grantKey;

    @Column(name = "claimed_order_id")
    private UUID claimedOrderId;

    @Column(name = "claimed_at")
    private OffsetDateTime claimedAt;

    @Column(name = "expires_at")
    private OffsetDateTime expiresAt;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    /** Lo usa Hibernate. */
    protected UserReward() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getProductId() {
        return productId;
    }

    public ProductType getProductType() {
        return productType;
    }

    public RewardSource getSource() {
        return source;
    }

    public RewardStatus getStatus() {
        return status;
    }

    public String getGrantKey() {
        return grantKey;
    }

    public UUID getClaimedOrderId() {
        return claimedOrderId;
    }

    public OffsetDateTime getClaimedAt() {
        return claimedAt;
    }

    public OffsetDateTime getExpiresAt() {
        return expiresAt;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
