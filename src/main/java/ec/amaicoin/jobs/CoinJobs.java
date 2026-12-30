package ec.amaicoin.jobs;

import ec.amaicoin.db.api.economy.EconomyDb;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Vence el TiendaCoin de quien lleva meses sin actividad (RF-MON-01.7). */
@Component
public class CoinJobs {

    private final JobRunner tareas;
    private final EconomyDb db;

    public CoinJobs(JobRunner tareas, EconomyDb db) {
        this.tareas = tareas;
        this.db = db;
    }

    @Scheduled(cron = "0 20 0 * * *", zone = "${amaicoin.scheduler.zone}")
    public void expireInactiveCoins() {
        tareas.run("vencer TiendaCoin sin actividad", db::expireInactiveCoins);
    }
}
