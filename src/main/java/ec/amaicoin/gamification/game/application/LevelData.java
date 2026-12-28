package ec.amaicoin.gamification.game.application;

import ec.amaicoin.domain.enums.GameDifficulty;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * Las reglas de un nivel. Los rangos y su coherencia los comprueba la base. {@code maxScore} y {@code maxScorePerSecond}
 * marcan hasta dónde un puntaje es creíble. {@code difficulty} es un objeto con los ajustes que lee la PWA.
 */
public record LevelData(@NotNull GameDifficulty level, @NotNull @Positive Integer roundSeconds,
        @NotNull @Positive Integer roundHearts, @NotNull @Positive Integer minSeconds,
        @NotNull @PositiveOrZero Integer goalScore, @NotNull @Positive Integer maxScore,
        @NotNull @Positive Integer maxScorePerSecond,
        @NotNull @PositiveOrZero @Digits(integer = 1, fraction = 6) BigDecimal rewardTc,
        @NotNull @Positive Integer winsToLevelUp, UUID bonusProductId, @NotNull @Positive Integer bonusQuantity,
        @NotNull @Positive Integer bonusMaxPerWeek, @NotNull JsonNode difficulty, @NotNull Long version) {
}
