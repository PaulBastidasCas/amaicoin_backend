package ec.amaicoin.domain.entity.security;

import ec.amaicoin.domain.enums.LoginMethod;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Intento de ingreso. El correo se guarda solo como hash. Lo escriben las funciones {@code fn_auth_*} y lo ve el
 * administrador.
 */
@Entity
@Immutable
@Table(name = "login_attempts")
public class LoginAttempt {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "email_hash")
    private String emailHash;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "method")
    private LoginMethod method;

    @Column(name = "success")
    private boolean success;

    @Column(name = "failure_reason")
    private String failureReason;

    @Column(name = "ip")
    private String ip;

    @Column(name = "user_agent")
    private String userAgent;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @Column(name = "session_family_id")
    private UUID sessionFamilyId;

    /** Lo usa Hibernate. */
    protected LoginAttempt() {
    }

    public Long getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getEmailHash() {
        return emailHash;
    }

    public LoginMethod getMethod() {
        return method;
    }

    public boolean isSuccess() {
        return success;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public String getIp() {
        return ip;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public UUID getSessionFamilyId() {
        return sessionFamilyId;
    }
}
