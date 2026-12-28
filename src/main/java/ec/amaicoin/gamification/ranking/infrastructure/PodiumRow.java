package ec.amaicoin.gamification.ranking.infrastructure;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Un puesto de un podio cerrado. Sin {@code publicName}, esa cuenta ya no existe. */
public record PodiumRow(LocalDate periodStart, int position, String publicName, int score, String rewardName,
        Integer rewardQuantity, BigDecimal rewardStoreCoin) {
}
