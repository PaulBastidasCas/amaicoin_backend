package ec.amaicoin.gamification.reward.application;

import ec.amaicoin.db.api.gamification.GamificationDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.gamification.reward.infrastructure.PhysicalReward;
import ec.amaicoin.gamification.reward.infrastructure.RewardReader;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Los premios físicos (RF-GAM-05): se retiran en un pedido, como una línea gratuita, antes de que venzan. */
@Service
@DbRetry
@Transactional
public class RewardService {

    private final GamificationDb db;
    private final RewardReader premios;

    public RewardService(GamificationDb db, RewardReader premios) {
        this.db = db;
        this.premios = premios;
    }

    @Transactional(readOnly = true)
    public List<PhysicalReward> list(UUID userId) {
        return premios.findByUser(userId);
    }

    /** Es falso si ese regalo ya se había entregado o el estudiante ya tiene esa prenda. */
    public boolean grant(RewardGrant regalo) {
        return db.grantReward(regalo.userId(), regalo.productId(), regalo.quantity(), regalo.note(),
                regalo.requestKey());
    }

    /** También si ya venció. Los días se cuentan desde hoy. */
    public void extend(UUID rewardId, int dias, String nota) {
        db.extendReward(rewardId, dias, nota);
    }
}
