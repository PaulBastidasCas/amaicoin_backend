package ec.amaicoin.jobs;

import ec.amaicoin.db.api.gamification.GamificationDb;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Vence los premios físicos que nadie retiró a tiempo. */
@Component
public class RewardJobs {

    private final JobRunner tareas;
    private final GamificationDb db;

    public RewardJobs(JobRunner tareas, GamificationDb db) {
        this.tareas = tareas;
        this.db = db;
    }

    @Scheduled(cron = "0 10 0 * * *", zone = "${amaicoin.scheduler.zone}")
    public void expireRewards() {
        tareas.run("vencer premios físicos", db::expireRewards);
    }
}
