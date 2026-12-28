package ec.amaicoin.commerce.report.infrastructure;

import ec.amaicoin.db.report.ReportQueries;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** La consulta {@code productos_vendidos}. */
@Component
public class ProductSalesReader {

    private final ReportQueries reportes;

    public ProductSalesReader(ReportQueries reportes) {
        this.reportes = reportes;
    }

    public List<ProductSales> findLastDays(int dias) {
        return reportes.list("productos_vendidos", ProductSales.class, Map.of("dias", dias));
    }
}
