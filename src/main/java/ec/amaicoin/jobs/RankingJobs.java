package ec.amaicoin.jobs;

import ec.amaicoin.db.api.gamification.GamificationDb;
import ec.amaicoin.domain.enums.RankingKind;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Cierra los rankings y entrega sus premios. Se intenta cada noche y no solo la del cierre: si esa vez falló o el servidor
 * estaba apagado, los premios llegan al otro día y no a la semana o al mes siguiente. Lo que ya se cerró no cambia.
 */
@Component
public class RankingJobs {

    private final JobRunner tareas;
    private final GamificationDb db;

    public RankingJobs(JobRunner tareas, GamificationDb db) {
        this.tareas = tareas;
        this.db = db;
    }

    @Scheduled(cron = "0 5 0 * * *", zone = "${amaicoin.scheduler.zone}")
    public void closeWeeklyPoints() {
        cerrar(RankingKind.WEEKLY_POINTS);
    }

    /** A las 00:30, cuando ya terminó cualquier partida que empezó antes de la medianoche. */
    @Scheduled(cron = "0 30 0 * * *", zone = "${amaicoin.scheduler.zone}")
    public void closeWeeklyGames() {
        cerrar(RankingKind.WEEKLY_GAME);
    }

    @Scheduled(cron = "0 10 0 * * *", zone = "${amaicoin.scheduler.zone}")
    public void closeMonthlyAvatar() {
        cerrar(RankingKind.MONTHLY_AVATAR);
    }

    private void cerrar(RankingKind tipo) {
        tareas.run("cerrar el ranking " + tipo, () -> db.closeRanking(tipo));
    }
}
