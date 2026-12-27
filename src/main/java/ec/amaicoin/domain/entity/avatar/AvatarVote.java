package ec.amaicoin.domain.entity.avatar;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.UuidGenerator;

/**
 * Votos del concurso mensual de avatares. Inmutable. Escritura: INSERT por JPA (el votante es el actor; un trigger
 * valida cupo y elegibilidad).
 */
@Entity
@DynamicUpdate
@Table(name = "avatar_votes")
public class AvatarVote {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(name = "id")
    private UUID id;

    @Column(name = "voter_id", updatable = false)
    private UUID voterId;

    @Column(name = "target_user_id", updatable = false)
    private UUID targetUserId;

    @Column(name = "period_month", insertable = false, updatable = false)
    private LocalDate periodMonth;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    /** Lo usa Hibernate. */
    protected AvatarVote() {
    }

    /** El mes lo pone la base. */
    public AvatarVote(UUID voterId, UUID targetUserId) {
        this.voterId = voterId;
        this.targetUserId = targetUserId;
    }

    public UUID getId() {
        return id;
    }

    public UUID getVoterId() {
        return voterId;
    }

    public UUID getTargetUserId() {
        return targetUserId;
    }

    public LocalDate getPeriodMonth() {
        return periodMonth;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
