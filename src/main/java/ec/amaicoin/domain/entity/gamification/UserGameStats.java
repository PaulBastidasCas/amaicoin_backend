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
 * Giros, cambios de personaje y racha de la ruleta (caché de {@code wallet_ledger} y de la ruleta) y personaje
 * inicial. Solo lectura para la aplicación.
 */
@Entity
@Immutable
@Table(name = "user_game_stats")
public class UserGameStats {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "spins_count")
    private int spinsCount;

    @Column(name = "last_free_spin_date")
    private LocalDate lastFreeSpinDate;

    @Column(name = "daily_streak")
    private int dailyStreak;

    @Column(name = "best_streak")
    private int bestStreak;

    @Column(name = "base_character_id")
    private UUID baseCharacterId;

    @Column(name = "character_changes")
    private int characterChanges;

    @Column(name = "character_credits")
    private int characterCredits;

    @Column(name = "version")
    private long version;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    /** Lo usa Hibernate. */
    protected UserGameStats() {
    }

    public UUID getUserId() {
        return userId;
    }

    public int getSpinsCount() {
        return spinsCount;
    }

    public LocalDate getLastFreeSpinDate() {
        return lastFreeSpinDate;
    }

    public int getDailyStreak() {
        return dailyStreak;
    }

    public int getBestStreak() {
        return bestStreak;
    }

    public UUID getBaseCharacterId() {
        return baseCharacterId;
    }

    public int getCharacterChanges() {
        return characterChanges;
    }

    public int getCharacterCredits() {
        return characterCredits;
    }

    public long getVersion() {
        return version;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
