package ec.amaicoin.jobs;

import ec.amaicoin.db.api.DbApi;
import ec.amaicoin.domain.enums.RankingKind;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Cierra los rankings y entrega sus premios. Si el servidor estuvo caído, el siguiente cierre recupera lo pendiente. */
@Component
public class RankingJobs {

    private final JobRunner tareas;
    private final DbApi db;

    public RankingJobs(JobRunner tareas, DbApi db) {
        this.tareas = tareas;
        this.db = db;
    }

    @Scheduled(cron = "0 5 0 * * MON", zone = "${amaicoin.scheduler.zone}")
    public void closeWeeklyPoints() {
        cerrar(RankingKind.WEEKLY_POINTS);
    }

    /** A las 00:30, cuando ya terminó cualquier partida que empezó antes de la medianoche. */
    @Scheduled(cron = "0 30 0 * * SUN", zone = "${amaicoin.scheduler.zone}")
    public void closeWeeklyGames() {
        cerrar(RankingKind.WEEKLY_GAME);
    }

    @Scheduled(cron = "0 10 0 1 * *", zone = "${amaicoin.scheduler.zone}")
    public void closeMonthlyAvatar() {
        cerrar(RankingKind.MONTHLY_AVATAR);
    }

    private void cerrar(RankingKind tipo) {
        tareas.run("cerrar el ranking " + tipo, () -> db.closeRanking(tipo));
    }
}
