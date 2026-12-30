package ec.amaicoin.jobs;

import ec.amaicoin.db.api.economy.EconomyDb;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Programa la siguiente temporada del Pase cuando se cierran las ventas de la actual (RF-PAS-01.12). */
@Component
public class PassJobs {

    private final JobRunner tareas;
    private final EconomyDb db;

    public PassJobs(JobRunner tareas, EconomyDb db) {
        this.tareas = tareas;
        this.db = db;
    }

    @Scheduled(cron = "0 40 0 * * *", zone = "${amaicoin.scheduler.zone}")
    public void rollSeason() {
        tareas.run("programar la siguiente temporada del Pase", db::rollPassSeason);
    }
}
