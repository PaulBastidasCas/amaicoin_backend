package ec.amaicoin.domain.entity.economy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * Niveles completados por cada estudiante en cada temporada y si compró el Pase. Solo lectura para la aplicación;
 * la escriben las partidas, las entregas y {@code fn_admin_grant_pass}.
 */
@Entity
@Immutable
@Table(name = "user_pass_progress")
public class UserPassProgress {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "season_id")
    private UUID seasonId;

    @Column(name = "level")
    private int level;

    @Column(name = "premium_at")
    private OffsetDateTime premiumAt;

    @Column(name = "premium_order_id")
    private UUID premiumOrderId;

    @Column(name = "version")
    private long version;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    /** Lo usa Hibernate. */
    protected UserPassProgress() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getSeasonId() {
        return seasonId;
    }

    public int getLevel() {
        return level;
    }

    public OffsetDateTime getPremiumAt() {
        return premiumAt;
    }

    public UUID getPremiumOrderId() {
        return premiumOrderId;
    }

    public long getVersion() {
        return version;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
