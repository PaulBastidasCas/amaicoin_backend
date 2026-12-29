package ec.amaicoin.jobs;

import ec.amaicoin.db.api.DbApi;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Vence los premios físicos que nadie retiró a tiempo. */
@Component
public class RewardJobs {

    private final JobRunner tareas;
    private final DbApi db;

    public RewardJobs(JobRunner tareas, DbApi db) {
        this.tareas = tareas;
        this.db = db;
    }

    @Scheduled(cron = "0 10 0 * * *", zone = "${amaicoin.scheduler.zone}")
    public void expireRewards() {
        tareas.run("vencer premios físicos", db::expireRewards);
    }
}
