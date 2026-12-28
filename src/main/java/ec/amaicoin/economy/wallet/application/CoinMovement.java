package ec.amaicoin.economy.wallet.application;

import ec.amaicoin.domain.enums.CoinReason;
import ec.amaicoin.domain.view.economy.UserCoinHistoryView;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** Un movimiento de monedas: positivo si entran, negativo si salen. */
public record CoinMovement(Long id, OffsetDateTime createdAt, BigDecimal amount, CoinReason reason, String orderCode,
        String gameName, String note) {

    static CoinMovement of(UserCoinHistoryView v) {
        return new CoinMovement(v.getId(), v.getCreatedAt(), v.getAmount(), v.getReason(), v.getOrderCode(),
                v.getGameName(), v.getNote());
    }
}
