package ec.amaicoin.domain.entity.gamification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;

/**
 * Juegos de la PWA: corazones gratis de cada día, partidas por día y ranking semanal; las reglas de cada nivel
 * están en {@code game_levels}. Nacen apagados. Escritura: JPA (ADMIN), auditada; no se borran.
 */
@Entity
@DynamicUpdate
@Table(name = "games")
public class Game {

    @Id
    @Column(name = "code")
    private String code;

    @Column(name = "name")
    private String name;

    @Column(name = "description")
    private String description;

    @Column(name = "image_url")
    private String imageUrl;

    @Column(name = "sort_order")
    private int sortOrder;

    @Column(name = "is_active")
    private boolean isActive;

    @Column(name = "daily_hearts")
    private int dailyHearts = 3;

    @Column(name = "max_sessions_per_day")
    private Integer maxSessionsPerDay;

    @Column(name = "ranking_top_n")
    private int rankingTopN = 3;

    @Column(name = "ranking_reward_product_id")
    private UUID rankingRewardProductId;

    @Column(name = "ranking_reward_quantity")
    private int rankingRewardQuantity = 1;

    @Column(name = "ranking_reward_tc")
    private BigDecimal rankingRewardTc = BigDecimal.ZERO;

    @Version
    @Column(name = "version")
    private long version;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private OffsetDateTime updatedAt;

    /** Lo usa Hibernate. */
    protected Game() {
    }

    /** Nace apagado, y la base crea sus tres niveles. El código no cambia después. */
    public Game(String code, String name) {
        this.code = code;
        this.name = name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public void setImageUrl(String imageUrl) {
        this.imageUrl = imageUrl;
    }

    public void setSortOrder(int sortOrder) {
        this.sortOrder = sortOrder;
    }

    public void setActive(boolean active) {
        this.isActive = active;
    }

    public void setDailyHearts(int dailyHearts) {
        this.dailyHearts = dailyHearts;
    }

    public void setMaxSessionsPerDay(Integer maxSessionsPerDay) {
        this.maxSessionsPerDay = maxSessionsPerDay;
    }

    public void setRankingTopN(int rankingTopN) {
        this.rankingTopN = rankingTopN;
    }

    public void setRankingRewardProductId(UUID rankingRewardProductId) {
        this.rankingRewardProductId = rankingRewardProductId;
    }

    public void setRankingRewardQuantity(int rankingRewardQuantity) {
        this.rankingRewardQuantity = rankingRewardQuantity;
    }

    public void setRankingRewardTc(BigDecimal rankingRewardTc) {
        this.rankingRewardTc = rankingRewardTc;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public boolean isActive() {
        return isActive;
    }

    public int getDailyHearts() {
        return dailyHearts;
    }

    public Integer getMaxSessionsPerDay() {
        return maxSessionsPerDay;
    }

    public int getRankingTopN() {
        return rankingTopN;
    }

    public UUID getRankingRewardProductId() {
        return rankingRewardProductId;
    }

    public int getRankingRewardQuantity() {
        return rankingRewardQuantity;
    }

    public BigDecimal getRankingRewardTc() {
        return rankingRewardTc;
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
