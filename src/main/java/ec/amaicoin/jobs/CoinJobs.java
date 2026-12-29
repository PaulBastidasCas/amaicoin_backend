package ec.amaicoin.jobs;

import ec.amaicoin.db.api.DbApi;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Vence el TiendaCoin de quien lleva meses sin actividad (RF-MON-01.7). */
@Component
public class CoinJobs {

    private final JobRunner tareas;
    private final DbApi db;

    public CoinJobs(JobRunner tareas, DbApi db) {
        this.tareas = tareas;
        this.db = db;
    }

    @Scheduled(cron = "0 20 0 * * *", zone = "${amaicoin.scheduler.zone}")
    public void expireInactiveCoins() {
        tareas.run("vencer TiendaCoin sin actividad", db::expireInactiveCoins);
    }
}
