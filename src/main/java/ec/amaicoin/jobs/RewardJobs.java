package ec.amaicoin.jobs;

import ec.amaicoin.db.api.DbApi;
import ec.amaicoin.db.channel.DbChannel;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Vence los premios físicos que nadie retiró a tiempo. */
@Component
public class RewardJobs {

    private final DbApi db;

    public RewardJobs(DbApi db) {
        this.db = db;
    }

    @Scheduled(cron = "0 10 0 * * *", zone = "${amaicoin.scheduler.zone}")
    public void expireRewards() {
        try (DbChannel.Scope canal = DbChannel.ADMIN.open()) {
            db.expireRewards();
        }
    }
}
