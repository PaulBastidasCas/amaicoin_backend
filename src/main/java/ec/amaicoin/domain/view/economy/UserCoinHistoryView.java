package ec.amaicoin.domain.view.economy;

import ec.amaicoin.domain.enums.CoinReason;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Estudiante: su historial de monedas, fragmento por fragmento. Filtra por {@code user_id}: así usa su índice. */
@Entity
@Immutable
@Table(name = "vw_user_coin_history")
public class UserCoinHistoryView {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @Column(name = "created_at_local")
    private LocalDateTime createdAtLocal;

    @Column(name = "coin_name")
    private String coinName;

    @Column(name = "amount")
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "reason")
    private CoinReason reason;

    @Column(name = "order_code")
    private String orderCode;

    @Column(name = "game_name")
    private String gameName;

    @Column(name = "note")
    private String note;

    /** Lo usa Hibernate. */
    protected UserCoinHistoryView() {
    }

    public Long getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getCreatedAtLocal() {
        return createdAtLocal;
    }

    public String getCoinName() {
        return coinName;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public CoinReason getReason() {
        return reason;
    }

    public String getOrderCode() {
        return orderCode;
    }

    public String getGameName() {
        return gameName;
    }

    public String getNote() {
        return note;
    }
}
