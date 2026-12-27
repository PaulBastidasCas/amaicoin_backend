package ec.amaicoin.domain.entity.gamification;

import ec.amaicoin.domain.enums.GameDifficulty;
import ec.amaicoin.domain.enums.GameSessionStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Partidas de cada juego, con copia de las reglas al empezar, si ganó, puntaje, detalle y premio. API
 * {@code fn_game_start}, {@code fn_game_finish}, {@code fn_game_abandon} y {@code fn_admin_void_game_session}.
 */
@Entity
@Immutable
@Table(name = "game_sessions")
public class GameSession {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "game_code")
    private String gameCode;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "level")
    private GameDifficulty level;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "status")
    private GameSessionStatus status;

    @Column(name = "round_hearts")
    private int roundHearts;

    @Column(name = "free_hearts")
    private int freeHearts;

    @Column(name = "started_at")
    private OffsetDateTime startedAt;

    @Column(name = "expires_at")
    private OffsetDateTime expiresAt;

    @Column(name = "round_seconds")
    private int roundSeconds;

    @Column(name = "min_seconds")
    private int minSeconds;

    @Column(name = "goal_score")
    private int goalScore;

    @Column(name = "max_score")
    private int maxScore;

    @Column(name = "max_score_per_second")
    private int maxScorePerSecond;

    @Column(name = "reward_tc")
    private BigDecimal rewardTc;

    @Column(name = "wins_to_level_up")
    private int winsToLevelUp;

    @Column(name = "offer_product_id")
    private UUID offerProductId;

    @Column(name = "offer_quantity")
    private int offerQuantity;

    @Column(name = "offer_max_per_week")
    private int offerMaxPerWeek;

    @Column(name = "finished_at")
    private OffsetDateTime finishedAt;

    @Column(name = "won")
    private Boolean won;

    @Column(name = "hearts_left")
    private Integer heartsLeft;

    @Column(name = "score")
    private Integer score;

    @Column(name = "reward_store_coin")
    private BigDecimal rewardStoreCoin;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "unlocked_level")
    private GameDifficulty unlockedLevel;

    @Column(name = "bonus_product_id")
    private UUID bonusProductId;

    @Column(name = "flagged")
    private boolean flagged;

    @Column(name = "details")
    private String details;

    @Column(name = "voided_by")
    private UUID voidedBy;

    @Column(name = "voided_at")
    private OffsetDateTime voidedAt;

    @Column(name = "void_note")
    private String voidNote;

    /** Lo usa Hibernate. */
    protected GameSession() {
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

    public GameDifficulty getLevel() {
        return level;
    }

    public GameSessionStatus getStatus() {
        return status;
    }

    public int getRoundHearts() {
        return roundHearts;
    }

    public int getFreeHearts() {
        return freeHearts;
    }

    public OffsetDateTime getStartedAt() {
        return startedAt;
    }

    public OffsetDateTime getExpiresAt() {
        return expiresAt;
    }

    public int getRoundSeconds() {
        return roundSeconds;
    }

    public int getMinSeconds() {
        return minSeconds;
    }

    public int getGoalScore() {
        return goalScore;
    }

    public int getMaxScore() {
        return maxScore;
    }

    public int getMaxScorePerSecond() {
        return maxScorePerSecond;
    }

    public BigDecimal getRewardTc() {
        return rewardTc;
    }

    public int getWinsToLevelUp() {
        return winsToLevelUp;
    }

    public UUID getOfferProductId() {
        return offerProductId;
    }

    public int getOfferQuantity() {
        return offerQuantity;
    }

    public int getOfferMaxPerWeek() {
        return offerMaxPerWeek;
    }

    public OffsetDateTime getFinishedAt() {
        return finishedAt;
    }

    public Boolean isWon() {
        return won;
    }

    public Integer getHeartsLeft() {
        return heartsLeft;
    }

    public Integer getScore() {
        return score;
    }

    public BigDecimal getRewardStoreCoin() {
        return rewardStoreCoin;
    }

    public GameDifficulty getUnlockedLevel() {
        return unlockedLevel;
    }

    public UUID getBonusProductId() {
        return bonusProductId;
    }

    public boolean isFlagged() {
        return flagged;
    }

    public String getDetails() {
        return details;
    }

    public UUID getVoidedBy() {
        return voidedBy;
    }

    public OffsetDateTime getVoidedAt() {
        return voidedAt;
    }

    public String getVoidNote() {
        return voidNote;
    }
}
