package ec.amaicoin.economy.pass.application;

import ec.amaicoin.domain.entity.economy.PassSeason;
import java.time.LocalDate;

/** En qué momento está una temporada del Pase. */
public enum SeasonStatus {
    /** Sin fechas: solo la ve el administrador. */
    DRAFT,
    SCHEDULED,
    CURRENT,
    FINISHED;

    static SeasonStatus of(PassSeason temporada, LocalDate hoy) {
        if (temporada.getStartsOn() == null) {
            return DRAFT;
        }
        if (temporada.getStartsOn().isAfter(hoy)) {
            return SCHEDULED;
        }
        return temporada.getEndsOn().isBefore(hoy) ? FINISHED : CURRENT;
    }
}
