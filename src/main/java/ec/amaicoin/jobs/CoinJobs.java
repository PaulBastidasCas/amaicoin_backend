package ec.amaicoin.jobs;

import ec.amaicoin.db.api.DbApi;
import ec.amaicoin.db.channel.DbChannel;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Vence el TiendaCoin de quien lleva meses sin actividad (RF-MON-01.7). */
@Component
public class CoinJobs {

    private final DbApi db;

    public CoinJobs(DbApi db) {
        this.db = db;
    }

    @Scheduled(cron = "0 20 0 * * *", zone = "${amaicoin.scheduler.zone}")
    public void expireInactiveCoins() {
        try (DbChannel.Scope canal = DbChannel.ADMIN.open()) {
            db.expireInactiveCoins();
        }
    }
}
