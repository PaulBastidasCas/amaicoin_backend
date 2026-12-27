package ec.amaicoin.domain.view.gamification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * Estudiante: su perfil (giros, racha, puntos, saldo, Pase, faltas y suspensiones, cambios de personaje, código de
 * invitación). Sus corazones y niveles, en {@code fn_get_games}; su Pase, en {@code fn_get_pass}.
 */
@Entity
@Immutable
@Table(name = "vw_user_game_profile")
public class UserGameProfileView {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "public_name")
    private String publicName;

    @Column(name = "referral_code")
    private String referralCode;

    @Column(name = "spins_count")
    private Integer spinsCount;

    @Column(name = "daily_streak")
    private Integer dailyStreak;

    @Column(name = "best_streak")
    private Integer bestStreak;

    @Column(name = "free_spin_available")
    private Boolean freeSpinAvailable;

    @Column(name = "weekly_points")
    private Integer weeklyPoints;

    @Column(name = "store_coin_balance")
    private BigDecimal storeCoinBalance;

    @Column(name = "member_until")
    private OffsetDateTime memberUntil;

    @Column(name = "missed_pickups")
    private Integer missedPickups;

    @Column(name = "cash_suspended_until")
    private OffsetDateTime cashSuspendedUntil;

    @Column(name = "fake_receipts")
    private Integer fakeReceipts;

    @Column(name = "deuna_suspended_until")
    private OffsetDateTime deunaSuspendedUntil;

    @Column(name = "free_character_changes")
    private Integer freeCharacterChanges;

    @Column(name = "character_credits")
    private Integer characterCredits;

    /** Lo usa Hibernate. */
    protected UserGameProfileView() {
    }

    public UUID getUserId() {
        return userId;
    }

    public String getPublicName() {
        return publicName;
    }

    public String getReferralCode() {
        return referralCode;
    }

    public Integer getSpinsCount() {
        return spinsCount;
    }

    public Integer getDailyStreak() {
        return dailyStreak;
    }

    public Integer getBestStreak() {
        return bestStreak;
    }

    public Boolean isFreeSpinAvailable() {
        return freeSpinAvailable;
    }

    public Integer getWeeklyPoints() {
        return weeklyPoints;
    }

    public BigDecimal getStoreCoinBalance() {
        return storeCoinBalance;
    }

    public OffsetDateTime getMemberUntil() {
        return memberUntil;
    }

    public Integer getMissedPickups() {
        return missedPickups;
    }

    public OffsetDateTime getCashSuspendedUntil() {
        return cashSuspendedUntil;
    }

    public Integer getFakeReceipts() {
        return fakeReceipts;
    }

    public OffsetDateTime getDeunaSuspendedUntil() {
        return deunaSuspendedUntil;
    }

    public Integer getFreeCharacterChanges() {
        return freeCharacterChanges;
    }

    public Integer getCharacterCredits() {
        return characterCredits;
    }
}
