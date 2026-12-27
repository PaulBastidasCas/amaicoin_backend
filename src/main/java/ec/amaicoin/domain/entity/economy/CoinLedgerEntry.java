package ec.amaicoin.domain.entity.economy;

import ec.amaicoin.domain.enums.CoinReason;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Libro de solo inserción de TiendaCoin, con 6 decimales, motivo, origen e idempotencia. Lo escriben solo funciones
 * SECURITY DEFINER.
 */
@Entity
@Immutable
@Table(name = "coin_ledger")
public class CoinLedgerEntry {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "amount")
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "reason")
    private CoinReason reason;

    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "game_session_id")
    private UUID gameSessionId;

    @Column(name = "idempotency_key")
    private String idempotencyKey;

    @Column(name = "note")
    private String note;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    /** Lo usa Hibernate. */
    protected CoinLedgerEntry() {
    }

    public Long getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public CoinReason getReason() {
        return reason;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public UUID getGameSessionId() {
        return gameSessionId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getNote() {
        return note;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
