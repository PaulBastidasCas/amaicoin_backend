package ec.amaicoin.domain.entity.gamification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * Podio de cada cierre de ranking (por compras, de avatares o de un juego) con su premio. La escribe
 * {@code sp_close_ranking}.
 */
@Entity
@Immutable
@Table(name = "ranking_results")
public class RankingResult {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "closure_id")
    private UUID closureId;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "rank_position")
    private int rankPosition;

    @Column(name = "score")
    private int score;

    @Column(name = "reward_product_id")
    private UUID rewardProductId;

    @Column(name = "reward_quantity")
    private Integer rewardQuantity;

    @Column(name = "reward_store_coin")
    private BigDecimal rewardStoreCoin;

    /** Lo usa Hibernate. */
    protected RankingResult() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getClosureId() {
        return closureId;
    }

    public UUID getUserId() {
        return userId;
    }

    public int getRankPosition() {
        return rankPosition;
    }

    public int getScore() {
        return score;
    }

    public UUID getRewardProductId() {
        return rewardProductId;
    }

    public Integer getRewardQuantity() {
        return rewardQuantity;
    }

    public BigDecimal getRewardStoreCoin() {
        return rewardStoreCoin;
    }
}
