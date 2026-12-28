package ec.amaicoin.gamification.wallet.application;

import ec.amaicoin.domain.view.gamification.RewardHistoryRow;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** Algo que ganó el estudiante y dónde. {@code reward} es un saldo, como HEARTS bloques, o el nombre de un producto. */
public record WonPrize(OffsetDateTime createdAt, String source, String reward, BigDecimal quantity) {

    static WonPrize of(RewardHistoryRow f) {
        return new WonPrize(f.createdAt(), f.source(), f.reward(), f.quantity());
    }
}
