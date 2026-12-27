package ec.amaicoin.domain.entity.security;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.DynamicUpdate;
import org.springframework.data.domain.Persistable;

/**
 * Sesión abierta en un dispositivo. Guarda solo el hash del refresh token. Se escribe por el canal de administración y a
 * nombre de su dueño.
 * <p>La base decide {@code created_at} y {@code family_started_at} y recorta {@code expires_at}: después de guardar una
 * sesión hay que volver a leerla.
 */
@Entity
@DynamicUpdate
@Table(name = "user_sessions")
public class UserSession implements Persistable<UUID> {

    private static final int MAX_USER_AGENT = 200;

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "user_id", updatable = false)
    private UUID userId;

    @Column(name = "family_id", updatable = false)
    private UUID familyId;

    @Column(name = "login_attempt_id", updatable = false)
    private Long loginAttemptId;

    @Column(name = "refresh_hash", updatable = false)
    private String refreshHash;

    @Column(name = "family_started_at", insertable = false, updatable = false)
    private OffsetDateTime familyStartedAt;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "expires_at", updatable = false)
    private OffsetDateTime expiresAt;

    @Column(name = "last_used_at")
    private OffsetDateTime lastUsedAt;

    @Column(name = "rotated_at")
    private OffsetDateTime rotatedAt;

    @Column(name = "replaced_by")
    private UUID replacedBy;

    @Column(name = "revoked_at")
    private OffsetDateTime revokedAt;

    @Column(name = "revoke_reason")
    private String revokeReason;

    @ColumnTransformer(write = "cast(? as inet)")
    @Column(name = "ip", updatable = false)
    private String ip;

    @Column(name = "user_agent", updatable = false)
    private String userAgent;

    @Transient
    private boolean isNew;

    /** Lo usa Hibernate. */
    protected UserSession() {
    }

    private UserSession(UUID userId, UUID familyId, Long loginAttemptId, String refreshHash, OffsetDateTime expiresAt,
            String ip, String userAgent) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.familyId = familyId;
        this.loginAttemptId = loginAttemptId;
        this.refreshHash = refreshHash;
        this.expiresAt = expiresAt;
        this.ip = ip;
        this.userAgent = userAgent == null ? null : userAgent.substring(0, Math.min(userAgent.length(), MAX_USER_AGENT));
        this.isNew = true;
    }

    /** La primera sesión de un ingreso, registrado hace menos de 2 minutos. */
    public static UserSession open(UUID userId, long loginAttemptId, String refreshHash, OffsetDateTime expiresAt,
            String ip, String userAgent) {
        return new UserSession(userId, UUID.randomUUID(), loginAttemptId, refreshHash, expiresAt, ip, userAgent);
    }

    /**
     * Cierra esta sesión y devuelve la que la reemplaza, sin guardarla. Antes de guardar la nueva hay que llamar a
     * {@code flush()}: Hibernate envía los INSERT antes que los UPDATE, y la base solo acepta una sesión si la anterior
     * ya quedó rotada (AP020).
     */
    public UserSession rotate(String newRefreshHash, OffsetDateTime newExpiresAt, String newIp, String newUserAgent,
            OffsetDateTime now) {
        UserSession siguiente = new UserSession(userId, familyId, null, newRefreshHash, newExpiresAt, newIp, newUserAgent);
        this.rotatedAt = now;
        this.lastUsedAt = now;
        this.replacedBy = siguiente.id;
        return siguiente;
    }

    /** Cierra la sesión. Una ya cerrada no cambia. */
    public void revoke(String reason, OffsetDateTime now) {
        if (revokedAt == null) {
            this.revokedAt = now;
            this.revokeReason = reason;
        }
    }

    /** Java elige el identificador, así que Spring Data necesita saber si la fila ya existe. */
    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PostPersist
    void markAsSaved() {
        this.isNew = false;
    }

    @Override
    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getFamilyId() {
        return familyId;
    }

    public Long getLoginAttemptId() {
        return loginAttemptId;
    }

    public String getRefreshHash() {
        return refreshHash;
    }

    public OffsetDateTime getFamilyStartedAt() {
        return familyStartedAt;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getExpiresAt() {
        return expiresAt;
    }

    public OffsetDateTime getLastUsedAt() {
        return lastUsedAt;
    }

    public OffsetDateTime getRotatedAt() {
        return rotatedAt;
    }

    public UUID getReplacedBy() {
        return replacedBy;
    }

    public OffsetDateTime getRevokedAt() {
        return revokedAt;
    }

    public String getRevokeReason() {
        return revokeReason;
    }

    public String getIp() {
        return ip;
    }

    public String getUserAgent() {
        return userAgent;
    }
}
