package ec.amaicoin.domain.entity.avatar;

import ec.amaicoin.domain.enums.ProductType;
import ec.amaicoin.domain.enums.RewardSource;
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
 * Armario: ítems de avatar de cada usuario con número de copia en ediciones limitadas. Inmutable; lo escriben solo
 * funciones.
 */
@Entity
@Immutable
@Table(name = "user_avatar_items")
public class UserAvatarItem {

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
    @Column(name = "acquired_via")
    private RewardSource acquiredVia;

    @Column(name = "serial_number")
    private Integer serialNumber;

    @Column(name = "acquired_at")
    private OffsetDateTime acquiredAt;

    /** Lo usa Hibernate. */
    protected UserAvatarItem() {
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

    public RewardSource getAcquiredVia() {
        return acquiredVia;
    }

    public Integer getSerialNumber() {
        return serialNumber;
    }

    public OffsetDateTime getAcquiredAt() {
        return acquiredAt;
    }
}
