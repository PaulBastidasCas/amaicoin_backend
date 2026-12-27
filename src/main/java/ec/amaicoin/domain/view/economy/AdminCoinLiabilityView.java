package ec.amaicoin.domain.view.economy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import org.hibernate.annotations.Immutable;

/**
 * ADMIN: TiendaCoin por gastar y su equivalencia en dólares.
 * <p>Siempre es una sola fila; el identificador es nominal.
 */
@Entity
@Immutable
@Table(name = "vw_admin_coin_liability")
public class AdminCoinLiabilityView {

    @Id
    @Column(name = "store_coin_outstanding")
    private BigDecimal storeCoinOutstanding;

    @Column(name = "store_coin_liability_usd")
    private BigDecimal storeCoinLiabilityUsd;

    /** Lo usa Hibernate. */
    protected AdminCoinLiabilityView() {
    }

    public BigDecimal getStoreCoinOutstanding() {
        return storeCoinOutstanding;
    }

    public BigDecimal getStoreCoinLiabilityUsd() {
        return storeCoinLiabilityUsd;
    }
}
