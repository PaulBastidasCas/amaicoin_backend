package ec.amaicoin.gamification.game.infrastructure;

import ec.amaicoin.db.report.ReportQueries;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Las consultas {@code resumen_juegos}, {@code partidas_por_revisar} y {@code jugadores_por_revisar}. */
@Component
public class GameReviewReader {

    private final ReportQueries reportes;

    public GameReviewReader(ReportQueries reportes) {
        this.reportes = reportes;
    }

    public List<GameUsage> usage(int dias) {
        return reportes.list("resumen_juegos", GameUsage.class, Map.of("dias", dias));
    }

    public List<SessionToReview> sessions(int dias) {
        return reportes.list("partidas_por_revisar", SessionToReview.class, Map.of("dias", dias));
    }

    public List<PlayerToReview> players(int dias) {
        return reportes.list("jugadores_por_revisar", PlayerToReview.class, Map.of("dias", dias));
    }
}
