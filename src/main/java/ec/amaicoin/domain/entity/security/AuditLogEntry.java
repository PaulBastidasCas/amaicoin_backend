package ec.amaicoin.domain.entity.security;

import ec.amaicoin.domain.enums.AuditCategory;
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
 * Registro de la bitácora: un cambio de datos administrativos o un evento de seguridad. Solo lo ve el administrador.
 * {@code changes} y {@code detail} son JSON.
 */
@Entity
@Immutable
@Table(name = "audit_log")
public class AuditLogEntry {

    @Id
    @Column(name = "id")
    private Long id;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "category")
    private AuditCategory category;

    @Column(name = "action")
    private String action;

    @Column(name = "actor_id")
    private UUID actorId;

    @Column(name = "subject_user_id")
    private UUID subjectUserId;

    @Column(name = "table_name")
    private String tableName;

    @Column(name = "row_key")
    private String rowKey;

    @Column(name = "changes")
    private String changes;

    @Column(name = "detail")
    private String detail;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    /** Lo usa Hibernate. */
    protected AuditLogEntry() {
    }

    public Long getId() {
        return id;
    }

    public AuditCategory getCategory() {
        return category;
    }

    public String getAction() {
        return action;
    }

    public UUID getActorId() {
        return actorId;
    }

    public UUID getSubjectUserId() {
        return subjectUserId;
    }

    public String getTableName() {
        return tableName;
    }

    public String getRowKey() {
        return rowKey;
    }

    public String getChanges() {
        return changes;
    }

    public String getDetail() {
        return detail;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
