package ec.amaicoin.jobs;

import ec.amaicoin.db.api.DbApi;
import ec.amaicoin.db.channel.DbChannel;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Programa la siguiente temporada del Pase cuando se cierran las ventas de la actual (RF-PAS-01.12). */
@Component
public class PassJobs {

    private final DbApi db;

    public PassJobs(DbApi db) {
        this.db = db;
    }

    @Scheduled(cron = "0 40 0 * * *", zone = "${amaicoin.scheduler.zone}")
    public void rollSeason() {
        try (DbChannel.Scope canal = DbChannel.ADMIN.open()) {
            db.rollPassSeason();
        }
    }
}
