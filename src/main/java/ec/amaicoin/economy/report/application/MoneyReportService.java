package ec.amaicoin.economy.report.application;

import ec.amaicoin.db.api.CommonDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.repository.economy.AdminCoinLiabilityRepository;
import ec.amaicoin.domain.repository.economy.LedgerMismatchesRepository;
import ec.amaicoin.domain.view.economy.AdminCoinLiabilityView;
import ec.amaicoin.domain.view.economy.LedgerMismatchRow;
import ec.amaicoin.economy.report.infrastructure.MoneyFlowReader;
import ec.amaicoin.economy.report.infrastructure.MoneyFlowRow;
import ec.amaicoin.web.support.DateRange;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Los reportes de dinero (RF-MON-08): cuánto entra y sale, cuánto se debe en TiendaCoin y si los saldos cuadran. */
@Service
@DbRetry
@Transactional(readOnly = true)
public class MoneyReportService {

    /** El TiendaCoin que los estudiantes todavía pueden gastar, en monedas y en dólares. */
    public record CoinLiability(BigDecimal storeCoin, BigDecimal usd) {
    }

    private final CommonDb db;
    private final MoneyFlowReader flujo;
    private final AdminCoinLiabilityRepository pasivo;
    private final LedgerMismatchesRepository diferencias;

    public MoneyReportService(CommonDb db, MoneyFlowReader flujo, AdminCoinLiabilityRepository pasivo,
            LedgerMismatchesRepository diferencias) {
        this.db = db;
        this.flujo = flujo;
        this.pasivo = pasivo;
        this.diferencias = diferencias;
    }

    /** El efectivo entra al entregar; una transferencia, al validarla, y sale si se devuelve. */
    public List<MoneyFlowRow> flow(LocalDate desde, LocalDate hasta) {
        DateRange dias = DateRange.of(desde, hasta, db.today());
        return flujo.findBetween(dias.from(), dias.to());
    }

    public CoinLiability liability() {
        AdminCoinLiabilityView total = pasivo.read();
        return new CoinLiability(total.getStoreCoinOutstanding(), total.getStoreCoinLiabilityUsd());
    }

    /** Debe estar vacía: una fila es un saldo que no coincide con su libro. */
    public List<LedgerMismatchRow> mismatches() {
        return diferencias.findMismatches();
    }
}
