package ec.amaicoin.domain.entity.gamification;

import ec.amaicoin.domain.enums.GameDifficulty;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Los tres niveles de cada juego (fácil, medio, difícil): duración, corazones de la ronda, puntaje, premio y
 * ajustes de dificultad. Escritura: JPA (ADMIN), auditada; no se borran.
 */
@Entity
@DynamicUpdate
@Table(name = "game_levels")
public class GameLevel {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "game_code", insertable = false, updatable = false)
    private String gameCode;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "level", insertable = false, updatable = false)
    private GameDifficulty level;

    @Column(name = "round_seconds", insertable = false)
    private int roundSeconds;

    @Column(name = "round_hearts", insertable = false)
    private int roundHearts;

    @Column(name = "min_seconds", insertable = false)
    private int minSeconds;

    @Column(name = "goal_score", insertable = false)
    private int goalScore;

    @Column(name = "max_score", insertable = false)
    private int maxScore;

    @Column(name = "max_score_per_second", insertable = false)
    private int maxScorePerSecond;

    @Column(name = "reward_tc", insertable = false)
    private BigDecimal rewardTc;

    @Column(name = "wins_to_level_up", insertable = false)
    private int winsToLevelUp;

    @Column(name = "bonus_product_id", insertable = false)
    private UUID bonusProductId;

    @Column(name = "bonus_quantity", insertable = false)
    private int bonusQuantity;

    @Column(name = "bonus_max_per_week", insertable = false)
    private int bonusMaxPerWeek;

    @ColumnTransformer(write = "cast(? as jsonb)")
    @Column(name = "difficulty", insertable = false)
    private String difficulty;

    @Version
    @Column(name = "version")
    private long version;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private OffsetDateTime updatedAt;

    /** Lo usa Hibernate. */
    protected GameLevel() {
    }

    public void setRoundSeconds(int roundSeconds) {
        this.roundSeconds = roundSeconds;
    }

    public void setRoundHearts(int roundHearts) {
        this.roundHearts = roundHearts;
    }

    public void setMinSeconds(int minSeconds) {
        this.minSeconds = minSeconds;
    }

    public void setGoalScore(int goalScore) {
        this.goalScore = goalScore;
    }

    public void setMaxScore(int maxScore) {
        this.maxScore = maxScore;
    }

    public void setMaxScorePerSecond(int maxScorePerSecond) {
        this.maxScorePerSecond = maxScorePerSecond;
    }

    public void setRewardTc(BigDecimal rewardTc) {
        this.rewardTc = rewardTc;
    }

    public void setWinsToLevelUp(int winsToLevelUp) {
        this.winsToLevelUp = winsToLevelUp;
    }

    public void setBonusProductId(UUID bonusProductId) {
        this.bonusProductId = bonusProductId;
    }

    public void setBonusQuantity(int bonusQuantity) {
        this.bonusQuantity = bonusQuantity;
    }

    public void setBonusMaxPerWeek(int bonusMaxPerWeek) {
        this.bonusMaxPerWeek = bonusMaxPerWeek;
    }

    /** Un objeto JSON con los ajustes propios del juego. */
    public void setDifficulty(String difficulty) {
        this.difficulty = difficulty;
    }

    public UUID getId() {
        return id;
    }

    public String getGameCode() {
        return gameCode;
    }

    public GameDifficulty getLevel() {
        return level;
    }

    public int getRoundSeconds() {
        return roundSeconds;
    }

    public int getRoundHearts() {
        return roundHearts;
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

    public UUID getBonusProductId() {
        return bonusProductId;
    }

    public int getBonusQuantity() {
        return bonusQuantity;
    }

    public int getBonusMaxPerWeek() {
        return bonusMaxPerWeek;
    }

    public String getDifficulty() {
        return difficulty;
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
