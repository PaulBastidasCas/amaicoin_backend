package ec.amaicoin.domain.entity.gamification;

import ec.amaicoin.domain.enums.LedgerReason;
import ec.amaicoin.domain.enums.WalletCurrency;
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
 * Ledger de puntos, corazones extra de cada juego, giros y cambios de personaje (idempotente). Solo inserción; lo
 * escriben solo funciones. Los puntos de la semana salen de aquí.
 */
@Entity
@Immutable
@Table(name = "wallet_ledger")
public class WalletLedgerEntry {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "user_id")
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "currency")
    private WalletCurrency currency;

    @Column(name = "delta")
    private int delta;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "reason")
    private LedgerReason reason;

    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "game_code")
    private String gameCode;

    @Column(name = "idempotency_key")
    private String idempotencyKey;

    @Column(name = "note")
    private String note;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    /** Lo usa Hibernate. */
    protected WalletLedgerEntry() {
    }

    public Long getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public WalletCurrency getCurrency() {
        return currency;
    }

    public int getDelta() {
        return delta;
    }

    public LedgerReason getReason() {
        return reason;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public String getGameCode() {
        return gameCode;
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
