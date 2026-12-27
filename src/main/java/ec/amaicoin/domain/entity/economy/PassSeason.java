package ec.amaicoin.domain.entity.economy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;

/**
 * Temporadas del Pase, una a la vez; sin fechas es un borrador. API {@code fn_admin_create_pass_season} y
 * {@code fn_admin_schedule_pass_season}; {@code sp_roll_pass_season} programa la siguiente. JPA solo name, y borrar
 * borradores (ADMIN).
 */
@Entity
@DynamicUpdate
@Table(name = "pass_seasons")
public class PassSeason {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "number", insertable = false, updatable = false)
    private int number;

    @Column(name = "name", insertable = false)
    private String name;

    @Column(name = "starts_on", insertable = false, updatable = false)
    private LocalDate startsOn;

    @Column(name = "ends_on", insertable = false, updatable = false)
    private LocalDate endsOn;

    @Column(name = "created_by", insertable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private OffsetDateTime updatedAt;

    /** Lo usa Hibernate. */
    protected PassSeason() {
    }

    public void setName(String name) {
        this.name = name;
    }

    public UUID getId() {
        return id;
    }

    public int getNumber() {
        return number;
    }

    public String getName() {
        return name;
    }

    public LocalDate getStartsOn() {
        return startsOn;
    }

    public LocalDate getEndsOn() {
        return endsOn;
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
