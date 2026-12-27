package ec.amaicoin.domain.view.gamification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/** Público: probabilidad vigente de cada premio de la ruleta. */
@Entity
@Immutable
@Table(name = "vw_roulette_odds")
public class RouletteOddsView {

    @Id
    @Column(name = "prize_id")
    private UUID prizeId;

    @Column(name = "label")
    private String label;

    @Column(name = "tier")
    private String tier;

    @Column(name = "product_id")
    private UUID productId;

    @Column(name = "quantity")
    private Integer quantity;

    @Column(name = "probability_pct")
    private BigDecimal probabilityPct;

    /** Lo usa Hibernate. */
    protected RouletteOddsView() {
    }

    public UUID getPrizeId() {
        return prizeId;
    }

    public String getLabel() {
        return label;
    }

    public String getTier() {
        return tier;
    }

    public UUID getProductId() {
        return productId;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public BigDecimal getProbabilityPct() {
        return probabilityPct;
    }
}
