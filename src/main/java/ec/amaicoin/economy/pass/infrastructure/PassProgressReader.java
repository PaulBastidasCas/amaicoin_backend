package ec.amaicoin.economy.pass.infrastructure;

import ec.amaicoin.db.report.ReportQueries;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** La consulta {@code avance_pase}. */
@Component
public class PassProgressReader {

    private final ReportQueries reportes;

    public PassProgressReader(ReportQueries reportes) {
        this.reportes = reportes;
    }

    /** @param numero el número de la temporada */
    public List<LevelReach> findBySeason(int numero) {
        return reportes.list("avance_pase", LevelReach.class, Map.of("temporada", numero));
    }
}
