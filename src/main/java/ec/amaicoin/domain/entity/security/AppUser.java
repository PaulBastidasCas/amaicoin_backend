package ec.amaicoin.domain.entity.security;

import ec.amaicoin.domain.enums.UserRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Cuenta de un estudiante, un vendedor o un administrador. Desde Java solo cambian el nombre, el alias, la cédula y la
 * pausa de los juegos; lo demás, con las funciones {@code fn_admin_*} y {@code fn_auth_*}.
 */
@Entity
@DynamicUpdate
@Table(name = "users")
public class AppUser {

    @Id
    @Column(name = "id")
    private UUID id;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "role", insertable = false, updatable = false)
    private UserRole role;

    @Column(name = "email", insertable = false, updatable = false)
    private String email;

    /** El buzón al que llega ese correo: la base lo calcula y no admite dos cuentas con el mismo. */
    @Column(name = "email_key", insertable = false, updatable = false)
    private String emailKey;

    @Column(name = "google_sub", insertable = false, updatable = false)
    private String googleSub;

    @Column(name = "full_name", insertable = false)
    private String fullName;

    @Column(name = "display_name", insertable = false)
    private String displayName;

    @Column(name = "cedula", insertable = false)
    private String cedula;

    @Column(name = "is_active", insertable = false, updatable = false)
    private boolean isActive;

    @Column(name = "is_blocked", insertable = false, updatable = false)
    private boolean isBlocked;

    @Column(name = "blocked_at", insertable = false, updatable = false)
    private OffsetDateTime blockedAt;

    @Column(name = "blocked_reason", insertable = false, updatable = false)
    private String blockedReason;

    @Column(name = "unblocked_at", insertable = false, updatable = false)
    private OffsetDateTime unblockedAt;

    @Column(name = "abandoned_orders_count", insertable = false, updatable = false)
    private int abandonedOrdersCount;

    @Column(name = "cash_suspended_until", insertable = false, updatable = false)
    private OffsetDateTime cashSuspendedUntil;

    @Column(name = "deuna_suspended_until", insertable = false, updatable = false)
    private OffsetDateTime deunaSuspendedUntil;

    @Column(name = "gamification_paused_until", insertable = false)
    private OffsetDateTime gamificationPausedUntil;

    @Column(name = "email_verified_at", insertable = false, updatable = false)
    private OffsetDateTime emailVerifiedAt;

    @Column(name = "last_login_at", insertable = false, updatable = false)
    private OffsetDateTime lastLoginAt;

    @Column(name = "referral_code", insertable = false, updatable = false)
    private String referralCode;

    @Column(name = "referred_by", insertable = false, updatable = false)
    private UUID referredBy;

    @Column(name = "referred_at", insertable = false, updatable = false)
    private OffsetDateTime referredAt;

    @Column(name = "referral_rewarded_at", insertable = false, updatable = false)
    private OffsetDateTime referralRewardedAt;

    @Column(name = "anonymized_at", insertable = false, updatable = false)
    private OffsetDateTime anonymizedAt;

    @Version
    @Column(name = "version")
    private long version;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private OffsetDateTime updatedAt;

    /** Lo usa Hibernate. */
    protected AppUser() {
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    /** Alias de los rankings; sin alias se muestra «Nombre I.». */
    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    /** El usuario la registra una vez; corregirla es del administrador (AP010). */
    public void setCedula(String cedula) {
        this.cedula = cedula;
    }

    /** El usuario solo alarga su pausa; acortarla es del administrador (AP010). */
    public void setGamificationPausedUntil(OffsetDateTime gamificationPausedUntil) {
        this.gamificationPausedUntil = gamificationPausedUntil;
    }

    public UUID getId() {
        return id;
    }

    public UserRole getRole() {
        return role;
    }

    public String getEmail() {
        return email;
    }

    public String getEmailKey() {
        return emailKey;
    }

    public String getGoogleSub() {
        return googleSub;
    }

    public String getFullName() {
        return fullName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getCedula() {
        return cedula;
    }

    public boolean isActive() {
        return isActive;
    }

    public boolean isBlocked() {
        return isBlocked;
    }

    public OffsetDateTime getBlockedAt() {
        return blockedAt;
    }

    public String getBlockedReason() {
        return blockedReason;
    }

    public OffsetDateTime getUnblockedAt() {
        return unblockedAt;
    }

    public int getAbandonedOrdersCount() {
        return abandonedOrdersCount;
    }

    public OffsetDateTime getCashSuspendedUntil() {
        return cashSuspendedUntil;
    }

    public OffsetDateTime getDeunaSuspendedUntil() {
        return deunaSuspendedUntil;
    }

    public OffsetDateTime getGamificationPausedUntil() {
        return gamificationPausedUntil;
    }

    public OffsetDateTime getEmailVerifiedAt() {
        return emailVerifiedAt;
    }

    public OffsetDateTime getLastLoginAt() {
        return lastLoginAt;
    }

    public String getReferralCode() {
        return referralCode;
    }

    public UUID getReferredBy() {
        return referredBy;
    }

    public OffsetDateTime getReferredAt() {
        return referredAt;
    }

    public OffsetDateTime getReferralRewardedAt() {
        return referralRewardedAt;
    }

    public OffsetDateTime getAnonymizedAt() {
        return anonymizedAt;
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
