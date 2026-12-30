package ec.amaicoin.economy.wallet.application;

import ec.amaicoin.db.api.economy.EconomyDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.economy.CoinBalance;
import ec.amaicoin.domain.repository.economy.CoinBalanceRepository;
import ec.amaicoin.domain.repository.economy.UserCoinHistoryRepository;
import ec.amaicoin.domain.repository.economy.UserWalletRepository;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.PageResponse;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** La billetera de TiendaCoin (RF-MON-01). El saldo nunca se escribe: sale del libro de movimientos. */
@Service
@DbRetry
@Transactional
public class WalletService {

    /** {@code applied} es falso si ese ajuste ya se había hecho. */
    public record AdjustmentResult(boolean applied, BigDecimal balance) {
    }

    private final EconomyDb db;
    private final UserWalletRepository billeteras;
    private final UserCoinHistoryRepository historial;
    private final CoinBalanceRepository saldos;

    public WalletService(EconomyDb db, UserWalletRepository billeteras, UserCoinHistoryRepository historial,
            CoinBalanceRepository saldos) {
        this.db = db;
        this.billeteras = billeteras;
        this.historial = historial;
        this.saldos = saldos;
    }

    @Transactional(readOnly = true)
    public WalletSummary get(UUID userId) {
        return billeteras.findById(userId).map(WalletSummary::of).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "WALLET_NOT_FOUND", "Esa cuenta no tiene billetera"));
    }

    /** Del último movimiento al primero. */
    @Transactional(readOnly = true)
    public PageResponse<CoinMovement> history(UUID userId, Pageable pagina) {
        return PageResponse.of(historial.findByUserIdOrderByIdDesc(userId, pagina), CoinMovement::of);
    }

    public AdjustmentResult adjust(CoinAdjustment ajuste) {
        boolean aplicado = db.adjustCoins(ajuste.userId(), ajuste.amount(), ajuste.note(), ajuste.reason(),
                ajuste.requestKey());
        return new AdjustmentResult(aplicado,
                saldos.findById(ajuste.userId()).map(CoinBalance::getBalance).orElse(BigDecimal.ZERO));
    }
}
