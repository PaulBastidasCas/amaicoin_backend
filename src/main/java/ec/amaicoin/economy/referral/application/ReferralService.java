package ec.amaicoin.economy.referral.application;

import ec.amaicoin.db.api.economy.EconomyDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.economy.referral.infrastructure.ReferralInfo;
import ec.amaicoin.economy.referral.infrastructure.ReferralReader;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Invitar amigos (RF-MON-10). El premio lo paga la base al entregar la primera compra con dinero del invitado. */
@Service
@DbRetry
@Transactional
public class ReferralService {

    private final EconomyDb db;
    private final ReferralReader lector;

    public ReferralService(EconomyDb db, ReferralReader lector) {
        this.db = db;
        this.lector = lector;
    }

    @Transactional(readOnly = true)
    public ReferralInfo get(UUID userId) {
        return lector.read(userId);
    }

    /** Se hace una sola vez. */
    public ReferralInfo setReferrer(UUID userId, String codigo) {
        db.setReferrer(userId, codigo);
        return lector.read(userId);
    }
}
