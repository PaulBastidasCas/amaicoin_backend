package ec.amaicoin.economy.compliance.application;

import ec.amaicoin.db.api.economy.EconomyDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.economy.compliance.infrastructure.PauseReader;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** La autoexclusión (RF-LEG-01.5): el estudiante pausa la ruleta y los juegos, y solo un administrador lo adelanta. */
@Service
@DbRetry
@Transactional
public class PauseService {

    private final EconomyDb db;
    private final PauseReader pausas;

    public PauseService(EconomyDb db, PauseReader pausas) {
        this.db = db;
        this.pausas = pausas;
    }

    /** Hasta cuándo dura, o {@code null} si no hay una pausa. */
    @Transactional(readOnly = true)
    public OffsetDateTime until(UUID userId) {
        return pausas.findActive(userId).orElse(null);
    }

    /** Si ya había una más larga, esa se mantiene. */
    public OffsetDateTime pause(UUID userId, int dias) {
        return db.pauseGamification(userId, dias);
    }

    /** Solo un administrador. */
    public void lift(UUID userId) {
        db.pauseGamification(userId, 0);
    }
}
