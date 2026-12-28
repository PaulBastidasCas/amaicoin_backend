package ec.amaicoin.gamification.roulette.application;

import ec.amaicoin.domain.entity.gamification.RoulettePrize;
import java.math.BigDecimal;
import java.util.UUID;

/** Un premio como lo ve el administrador, activo o no. */
public record PrizeDetail(UUID id, String label, String tier, UUID productId, int quantity, BigDecimal weight,
        boolean active) {

    static PrizeDetail of(RoulettePrize p) {
        return new PrizeDetail(p.getId(), p.getLabel(), p.getTier(), p.getProductId(), p.getQuantity(), p.getWeight(),
                p.isActive());
    }
}
