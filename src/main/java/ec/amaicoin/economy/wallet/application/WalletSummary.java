package ec.amaicoin.economy.wallet.application;

import ec.amaicoin.domain.view.economy.UserWalletView;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * La billetera del estudiante. {@code gameDailyCap} es hasta cuánto puede llegar hoy jugando, según lo que compró en los últimos
 * días. {@code coinsExpireAt} es cuándo vence el saldo si no hay actividad. {@code pinConfirmedUntil}
 * es hasta cuándo puede pagar montos altos sin volver a escribir el PIN.
 */
public record WalletSummary(String coinName, BigDecimal balance, BigDecimal gameEarnedToday, BigDecimal gameDailyCap,
        OffsetDateTime coinsExpireAt, OffsetDateTime memberUntil, boolean hasPin, boolean pinLocked,
        OffsetDateTime pinConfirmedUntil, boolean termsAccepted, boolean ageDeclared) {

    static WalletSummary of(UserWalletView v) {
        return new WalletSummary(v.getStoreCoinName(), v.getBalance(), v.getGameEarnedToday(), v.getGameDailyCap(),
                v.getCoinsExpireAt(), v.getMemberUntil(), v.isHasPin(), v.isPinLocked(), v.getStepUpUntil(),
                v.isTermsAccepted(), v.isAgeDeclared());
    }
}
