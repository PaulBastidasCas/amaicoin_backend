package ec.amaicoin.domain.entity.economy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/** Premios del Pase ya entregados, una sola vez cada uno. Solo inserción; la escriben solo funciones. */
@Entity
@Immutable
@Table(name = "user_pass_rewards")
public class UserPassReward {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "reward_id")
    private UUID rewardId;

    @Column(name = "duplicate_tc")
    private BigDecimal duplicateTc;

    @Column(name = "granted_at")
    private OffsetDateTime grantedAt;

    /** Lo usa Hibernate. */
    protected UserPassReward() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getRewardId() {
        return rewardId;
    }

    public BigDecimal getDuplicateTc() {
        return duplicateTc;
    }

    public OffsetDateTime getGrantedAt() {
        return grantedAt;
    }
}
