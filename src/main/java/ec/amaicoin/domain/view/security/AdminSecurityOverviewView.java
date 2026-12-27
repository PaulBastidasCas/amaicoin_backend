package ec.amaicoin.domain.view.security;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * Panel de seguridad: cuentas bloqueadas, con fallos recientes o con eventos de los últimos 30 días. Solo un
 * administrador ve filas.
 */
@Entity
@Immutable
@Table(name = "vw_admin_security_overview")
public class AdminSecurityOverviewView {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "email")
    private String email;

    @Column(name = "public_name")
    private String publicName;

    @Column(name = "password_failed_count")
    private Integer passwordFailedCount;

    @Column(name = "password_locked")
    private Boolean passwordLocked;

    @Column(name = "password_locked_at")
    private OffsetDateTime passwordLockedAt;

    @Column(name = "password_locked_until")
    private OffsetDateTime passwordLockedUntil;

    @Column(name = "pin_failed_count")
    private Integer pinFailedCount;

    @Column(name = "pin_locked")
    private Boolean pinLocked;

    @Column(name = "pin_locked_at")
    private OffsetDateTime pinLockedAt;

    @Column(name = "lock_count")
    private Integer lockCount;

    @Column(name = "failures_24h")
    private Long failures24h;

    @Column(name = "security_events_30d")
    private Long securityEvents30d;

    @Column(name = "open_sessions")
    private Long openSessions;

    /** Lo usa Hibernate. */
    protected AdminSecurityOverviewView() {
    }

    public UUID getUserId() {
        return userId;
    }

    public String getEmail() {
        return email;
    }

    public String getPublicName() {
        return publicName;
    }

    public Integer getPasswordFailedCount() {
        return passwordFailedCount;
    }

    public Boolean isPasswordLocked() {
        return passwordLocked;
    }

    public OffsetDateTime getPasswordLockedAt() {
        return passwordLockedAt;
    }

    public OffsetDateTime getPasswordLockedUntil() {
        return passwordLockedUntil;
    }

    public Integer getPinFailedCount() {
        return pinFailedCount;
    }

    public Boolean isPinLocked() {
        return pinLocked;
    }

    public OffsetDateTime getPinLockedAt() {
        return pinLockedAt;
    }

    public Integer getLockCount() {
        return lockCount;
    }

    public Long getFailures24h() {
        return failures24h;
    }

    public Long getSecurityEvents30d() {
        return securityEvents30d;
    }

    public Long getOpenSessions() {
        return openSessions;
    }
}
