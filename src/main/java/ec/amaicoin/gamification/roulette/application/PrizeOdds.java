package ec.amaicoin.gamification.roulette.application;

import ec.amaicoin.domain.view.gamification.RouletteOddsView;
import java.math.BigDecimal;
import java.util.UUID;

/** La probabilidad de un premio que hoy se puede entregar. Entre todos suman 100. */
public record PrizeOdds(UUID prizeId, String label, String tier, UUID productId, Integer quantity,
        BigDecimal probabilityPct) {

    static PrizeOdds of(RouletteOddsView v) {
        return new PrizeOdds(v.getPrizeId(), v.getLabel(), v.getTier(), v.getProductId(), v.getQuantity(),
                v.getProbabilityPct());
    }
}
