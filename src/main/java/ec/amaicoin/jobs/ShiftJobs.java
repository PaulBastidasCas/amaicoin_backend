package ec.amaicoin.jobs;

import ec.amaicoin.db.api.DbApi;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Vence los pedidos que nadie retiró o validó a tiempo y las partidas sin terminar (RF-TUR-01). */
@Component
public class ShiftJobs {

    private final JobRunner tareas;
    private final DbApi db;

    public ShiftJobs(JobRunner tareas, DbApi db) {
        this.tareas = tareas;
        this.db = db;
    }

    @Scheduled(cron = "0 */5 * * * *", zone = "${amaicoin.scheduler.zone}")
    public void closeFinishedShifts() {
        tareas.run("vencer pedidos sin retirar", db::closeFinishedShifts);
    }
}
