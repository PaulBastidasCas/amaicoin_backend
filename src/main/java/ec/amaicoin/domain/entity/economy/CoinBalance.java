package ec.amaicoin.domain.entity.economy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/** Saldo de TiendaCoin: caché de {@code coin_ledger}. Solo lectura para la aplicación. */
@Entity
@Immutable
@Table(name = "coin_balances")
public class CoinBalance {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "balance")
    private BigDecimal balance;

    @Column(name = "version")
    private long version;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    /** Lo usa Hibernate. */
    protected CoinBalance() {
    }

    public UUID getUserId() {
        return userId;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public long getVersion() {
        return version;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
