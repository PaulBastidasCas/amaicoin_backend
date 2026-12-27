package ec.amaicoin.domain.view.economy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/**
 * Monitoreo: saldos que no coinciden con su ledger (debe estar vacía).
 * <p>La vista no tiene una clave de una columna y el identificador es nominal: leída como entidad, Hibernate
 * repetiría filas. Se lee como {@link LedgerMismatchRow}.
 */
@Entity
@Immutable
@Table(name = "vw_ledger_mismatches")
public class LedgerMismatchesView {

    @Column(name = "cache")
    private String cache;

    @Id
    @Column(name = "key")
    private String key;

    @Column(name = "cached")
    private String cached;

    @Column(name = "from_ledger")
    private String fromLedger;

    /** Lo usa Hibernate. */
    protected LedgerMismatchesView() {
    }

    public String getCache() {
        return cache;
    }

    public String getKey() {
        return key;
    }

    public String getCached() {
        return cached;
    }

    public String getFromLedger() {
        return fromLedger;
    }
}
