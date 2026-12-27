package ec.amaicoin.domain.view.economy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/** Estudiante: su saldo de TiendaCoin, tope diario de los juegos, vencimiento, Pase, estado del PIN y reglamento. */
@Entity
@Immutable
@Table(name = "vw_user_wallet")
public class UserWalletView {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "store_coin_name")
    private String storeCoinName;

    @Column(name = "balance")
    private BigDecimal balance;

    @Column(name = "game_earned_today")
    private BigDecimal gameEarnedToday;

    @Column(name = "game_daily_cap")
    private BigDecimal gameDailyCap;

    @Column(name = "coins_expire_at")
    private OffsetDateTime coinsExpireAt;

    @Column(name = "member_until")
    private OffsetDateTime memberUntil;

    @Column(name = "has_pin")
    private Boolean hasPin;

    @Column(name = "pin_locked")
    private Boolean pinLocked;

    @Column(name = "step_up_until")
    private OffsetDateTime stepUpUntil;

    @Column(name = "terms_accepted")
    private Boolean termsAccepted;

    @Column(name = "age_declared")
    private Boolean ageDeclared;

    /** Lo usa Hibernate. */
    protected UserWalletView() {
    }

    public UUID getUserId() {
        return userId;
    }

    public String getStoreCoinName() {
        return storeCoinName;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public BigDecimal getGameEarnedToday() {
        return gameEarnedToday;
    }

    public BigDecimal getGameDailyCap() {
        return gameDailyCap;
    }

    public OffsetDateTime getCoinsExpireAt() {
        return coinsExpireAt;
    }

    public OffsetDateTime getMemberUntil() {
        return memberUntil;
    }

    public Boolean isHasPin() {
        return hasPin;
    }

    public Boolean isPinLocked() {
        return pinLocked;
    }

    public OffsetDateTime getStepUpUntil() {
        return stepUpUntil;
    }

    public Boolean isTermsAccepted() {
        return termsAccepted;
    }

    public Boolean isAgeDeclared() {
        return ageDeclared;
    }
}
