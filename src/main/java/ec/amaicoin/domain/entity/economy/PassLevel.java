package ec.amaicoin.domain.entity.economy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.UuidGenerator;

/**
 * Los 10 niveles de cada temporada y cuántas misiones pide cada uno. Escritura: JPA (ADMIN), auditada; empezada la
 * temporada, solo se hacen más fáciles.
 */
@Entity
@DynamicUpdate
@Table(name = "pass_levels")
public class PassLevel {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(name = "id")
    private UUID id;

    @Column(name = "season_id", updatable = false)
    private UUID seasonId;

    @Column(name = "level", updatable = false)
    private int level;

    @Column(name = "missions_required")
    private int missionsRequired;

    /** Lo usa Hibernate. */
    protected PassLevel() {
    }

    public PassLevel(UUID seasonId, int level, int missionsRequired) {
        this.seasonId = seasonId;
        this.level = level;
        this.missionsRequired = missionsRequired;
    }

    public void setMissionsRequired(int missionsRequired) {
        this.missionsRequired = missionsRequired;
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

    public int getMissionsRequired() {
        return missionsRequired;
    }
}
