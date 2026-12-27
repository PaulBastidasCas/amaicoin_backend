package ec.amaicoin.domain.entity.gamification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/** Quién canjeó cada código físico (uno por usuario y código). API {@code fn_redeem_code}. */
@Entity
@Immutable
@Table(name = "code_redemptions")
public class CodeRedemption {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "code_id")
    private UUID codeId;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "redeemed_at")
    private OffsetDateTime redeemedAt;

    /** Lo usa Hibernate. */
    protected CodeRedemption() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getCodeId() {
        return codeId;
    }

    public UUID getUserId() {
        return userId;
    }

    public OffsetDateTime getRedeemedAt() {
        return redeemedAt;
    }
}
