package ec.amaicoin.domain.entity.commerce;

import ec.amaicoin.domain.enums.ReceiptClaimStatus;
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
 * Reclamos de comprobantes DeUna rechazados: el cliente pide que se revise otra vez la captura que ya subió. Uno
 * por pedido, con la respuesta del ADMIN. API {@code fn_open_receipt_claim} y {@code fn_resolve_receipt_claim}.
 */
@Entity
@Immutable
@Table(name = "receipt_claims")
public class ReceiptClaim {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "claimed_reference")
    private String claimedReference;

    @Column(name = "message")
    private String message;

    @Column(name = "was_fake")
    private boolean wasFake;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "status")
    private ReceiptClaimStatus status;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @Column(name = "resolved_by")
    private UUID resolvedBy;

    @Column(name = "resolved_at")
    private OffsetDateTime resolvedAt;

    @Column(name = "answer")
    private String answer;

    /** Lo usa Hibernate. */
    protected ReceiptClaim() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public String getClaimedReference() {
        return claimedReference;
    }

    public String getMessage() {
        return message;
    }

    public boolean isWasFake() {
        return wasFake;
    }

    public ReceiptClaimStatus getStatus() {
        return status;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public UUID getResolvedBy() {
        return resolvedBy;
    }

    public OffsetDateTime getResolvedAt() {
        return resolvedAt;
    }

    public String getAnswer() {
        return answer;
    }
}
