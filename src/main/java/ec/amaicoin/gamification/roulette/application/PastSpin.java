package ec.amaicoin.gamification.roulette.application;

import ec.amaicoin.domain.entity.gamification.RouletteSpin;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Un giro ya hecho. */
public record PastSpin(UUID id, OffsetDateTime createdAt, boolean free, String prizeLabel) {

    static PastSpin of(RouletteSpin g) {
        return new PastSpin(g.getId(), g.getCreatedAt(), g.isFree(), g.getPrizeLabel());
    }
}
