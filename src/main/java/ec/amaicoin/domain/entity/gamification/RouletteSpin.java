package ec.amaicoin.domain.entity.gamification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * Todos los giros de la ruleta (gratis y extra) con su resultado. Un índice único permite un giro gratis por
 * usuario y día local. API {@code fn_spin_roulette}.
 */
@Entity
@Immutable
@Table(name = "roulette_spins")
public class RouletteSpin {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "spin_date")
    private LocalDate spinDate;

    @Column(name = "is_free")
    private boolean isFree;

    @Column(name = "prize_id")
    private UUID prizeId;

    @Column(name = "prize_label")
    private String prizeLabel;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    /** Lo usa Hibernate. */
    protected RouletteSpin() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public LocalDate getSpinDate() {
        return spinDate;
    }

    public boolean isFree() {
        return isFree;
    }

    public UUID getPrizeId() {
        return prizeId;
    }

    public String getPrizeLabel() {
        return prizeLabel;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
