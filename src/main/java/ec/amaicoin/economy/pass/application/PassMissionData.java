package ec.amaicoin.economy.pass.application;

import ec.amaicoin.domain.entity.economy.PassMission;
import ec.amaicoin.domain.enums.GameDifficulty;
import ec.amaicoin.domain.enums.PassMissionKind;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Una misión. Sin {@code id} es nueva. Las de juego admiten {@code gameCode} y {@code gameLevel}, que vale para ese nivel o
 * uno más difícil; {@code BUY_PRODUCTS}, un {@code productId}, y {@code BUY_ORDERS} exige {@code minOrderUsd}.
 */
public record PassMissionData(UUID id, @NotBlank @Size(max = 100) String title, @NotNull PassMissionKind kind,
        @NotNull @Min(1) @Max(1000) Integer target, @Size(max = 30) String gameCode, GameDifficulty gameLevel,
        UUID productId, @Positive @Digits(integer = 6, fraction = 2) BigDecimal minOrderUsd) {

    static PassMissionData of(PassMission m) {
        return new PassMissionData(m.getId(), m.getTitle(), m.getKind(), m.getTarget(), m.getGameCode(),
                m.getGameLevel(), m.getProductId(), m.getMinOrderUsd());
    }
}
