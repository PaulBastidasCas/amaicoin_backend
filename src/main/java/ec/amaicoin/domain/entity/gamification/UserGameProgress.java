package ec.amaicoin.domain.entity.gamification;

import ec.amaicoin.domain.enums.GameDifficulty;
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
 * Avance de cada estudiante en cada juego: corazones extra (caché de {@code wallet_ledger}) y gratis usados hoy,
 * nivel y victorias seguidas de la semana (vuelven a cero cada domingo) y mejores puntajes (caché de
 * {@code game_sessions}). Solo lectura para la aplicación; la escriben las funciones de partida.
 */
@Entity
@Immutable
@Table(name = "user_game_progress")
public class UserGameProgress {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "game_code")
    private String gameCode;

    @Column(name = "hearts")
    private int hearts;

    @Column(name = "hearts_day")
    private LocalDate heartsDay;

    @Column(name = "hearts_used")
    private int heartsUsed;

    @Column(name = "week_start")
    private LocalDate weekStart;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "unlocked_level")
    private GameDifficulty unlockedLevel;

    @Column(name = "win_streak")
    private int winStreak;

    @Column(name = "week_score")
    private int weekScore;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "week_level")
    private GameDifficulty weekLevel;

    @Column(name = "week_score_at")
    private OffsetDateTime weekScoreAt;

    @Column(name = "best_score")
    private int bestScore;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "best_level")
    private GameDifficulty bestLevel;

    @Column(name = "best_score_at")
    private OffsetDateTime bestScoreAt;

    @Column(name = "version")
    private long version;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    /** Lo usa Hibernate. */
    protected UserGameProgress() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getGameCode() {
        return gameCode;
    }

    public int getHearts() {
        return hearts;
    }

    public LocalDate getHeartsDay() {
        return heartsDay;
    }

    public int getHeartsUsed() {
        return heartsUsed;
    }

    public LocalDate getWeekStart() {
        return weekStart;
    }

    public GameDifficulty getUnlockedLevel() {
        return unlockedLevel;
    }

    public int getWinStreak() {
        return winStreak;
    }

    public int getWeekScore() {
        return weekScore;
    }

    public GameDifficulty getWeekLevel() {
        return weekLevel;
    }

    public OffsetDateTime getWeekScoreAt() {
        return weekScoreAt;
    }

    public int getBestScore() {
        return bestScore;
    }

    public GameDifficulty getBestLevel() {
        return bestLevel;
    }

    public OffsetDateTime getBestScoreAt() {
        return bestScoreAt;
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
