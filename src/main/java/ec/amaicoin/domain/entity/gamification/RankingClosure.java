package ec.amaicoin.domain.entity.gamification;

import ec.amaicoin.domain.enums.RankingKind;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Un cierre por periodo, tipo de ranking y juego: hace los cierres idempotentes. La escribe
 * {@code sp_close_ranking}.
 */
@Entity
@Immutable
@Table(name = "ranking_closures")
public class RankingClosure {

    @Id
    @Column(name = "id")
    private UUID id;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "kind")
    private RankingKind kind;

    @Column(name = "period_start")
    private LocalDate periodStart;

    @Column(name = "game_code")
    private String gameCode;

    @Column(name = "closed_by")
    private UUID closedBy;

    @Column(name = "closed_at")
    private OffsetDateTime closedAt;

    /** Lo usa Hibernate. */
    protected RankingClosure() {
    }

    public UUID getId() {
        return id;
    }

    public RankingKind getKind() {
        return kind;
    }

    public LocalDate getPeriodStart() {
        return periodStart;
    }

    public String getGameCode() {
        return gameCode;
    }

    public UUID getClosedBy() {
        return closedBy;
    }

    public OffsetDateTime getClosedAt() {
        return closedAt;
    }
}
