package ec.amaicoin.economy.report.infrastructure;

import ec.amaicoin.db.report.ReportQueries;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Component;

/** La consulta {@code flujo_dinero}. */
@Component
public class MoneyFlowReader {

    private final ReportQueries reportes;

    public MoneyFlowReader(ReportQueries reportes) {
        this.reportes = reportes;
    }

    public List<MoneyFlowRow> findBetween(LocalDate desde, LocalDate hasta) {
        return reportes.listBetween("flujo_dinero", "business_date", MoneyFlowRow.class, desde, hasta);
    }
}
