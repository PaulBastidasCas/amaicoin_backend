package ec.amaicoin.db.api.economy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** La temporada en curso para el estudiante de la sesión. Resultado de {@code fn_get_pass}. */
public record PassRow(UUID seasonId, int seasonNumber, String seasonName, LocalDate startsOn, LocalDate endsOn,
        int daysLeft, int level, Integer missionsRequired, Integer missionsDone, boolean hasPremium, UUID productId,
        BigDecimal price, BigDecimal coinPrice, boolean onSale, LocalDate saleEndsOn) {
}
