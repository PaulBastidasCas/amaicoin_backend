package ec.amaicoin.economy.pass.application;

import ec.amaicoin.domain.entity.economy.PassSeason;
import java.time.LocalDate;
import java.util.UUID;

/** Una temporada en la lista del administrador. */
public record SeasonSummary(UUID id, int number, String name, LocalDate startsOn, LocalDate endsOn,
        SeasonStatus status) {

    static SeasonSummary of(PassSeason t, LocalDate hoy) {
        return new SeasonSummary(t.getId(), t.getNumber(), t.getName(), t.getStartsOn(), t.getEndsOn(),
                SeasonStatus.of(t, hoy));
    }
}
