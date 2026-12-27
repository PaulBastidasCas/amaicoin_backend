package ec.amaicoin.domain.entity.economy;

import ec.amaicoin.domain.enums.PassTrack;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * Premio de cada nivel del Pase, uno gratuito y uno comprado: producto, TiendaCoin o ambos. Escritura: JPA (ADMIN),
 * auditada; empezada la temporada, no cambia.
 */
@Entity
@DynamicUpdate
@Table(name = "pass_rewards")
public class PassReward {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(name = "id")
    private UUID id;

    @Column(name = "season_id", updatable = false)
    private UUID seasonId;

    @Column(name = "level")
    private int level;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "track")
    private PassTrack track;

    @Column(name = "product_id")
    private UUID productId;

    @Column(name = "quantity")
    private int quantity = 1;

    @Column(name = "store_coin")
    private BigDecimal storeCoin;

    /** Lo usa Hibernate. */
    protected PassReward() {
    }

    public PassReward(UUID seasonId, int level, PassTrack track) {
        this.seasonId = seasonId;
        this.level = level;
        this.track = track;
    }

    public void setLevel(int level) {
        this.level = level;
    }

    public void setTrack(PassTrack track) {
        this.track = track;
    }

    public void setProductId(UUID productId) {
        this.productId = productId;
    }

    public void setQuantity(int quantity) {
        this.quantity = quantity;
    }

    public void setStoreCoin(BigDecimal storeCoin) {
        this.storeCoin = storeCoin;
    }

    public UUID getId() {
        return id;
    }

    public UUID getSeasonId() {
        return seasonId;
    }

    public int getLevel() {
        return level;
    }

    public PassTrack getTrack() {
        return track;
    }

    public UUID getProductId() {
        return productId;
    }

    public int getQuantity() {
        return quantity;
    }

    public BigDecimal getStoreCoin() {
        return storeCoin;
    }
}
