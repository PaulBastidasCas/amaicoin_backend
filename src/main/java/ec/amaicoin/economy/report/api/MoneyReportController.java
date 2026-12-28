package ec.amaicoin.economy.report.api;

import ec.amaicoin.domain.view.economy.LedgerMismatchRow;
import ec.amaicoin.economy.report.application.MoneyReportService;
import ec.amaicoin.economy.report.application.MoneyReportService.CoinLiability;
import ec.amaicoin.economy.report.infrastructure.MoneyFlowRow;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/reports/money")
public class MoneyReportController {

    private final MoneyReportService dinero;

    public MoneyReportController(MoneyReportService dinero) {
        this.dinero = dinero;
    }

    /** Las fechas van como 2026-12-31, incluidas las dos. Sin ellas, son los últimos 30 días. */
    @GetMapping("/flow")
    public List<MoneyFlowRow> flow(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return dinero.flow(from, to);
    }

    @GetMapping("/liability")
    public CoinLiability liability() {
        return dinero.liability();
    }

    @GetMapping("/mismatches")
    public List<LedgerMismatchRow> mismatches() {
        return dinero.mismatches();
    }
}
