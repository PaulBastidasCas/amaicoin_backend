package ec.amaicoin.db.api.economy;

import ec.amaicoin.domain.enums.GameDifficulty;
import ec.amaicoin.domain.enums.PassMissionKind;
import java.math.BigDecimal;
import java.util.UUID;

/** Una misión de la temporada en curso, con el avance del estudiante. Resultado de {@code fn_get_pass_missions}. */
public record PassMissionRow(UUID missionId, int level, String title, PassMissionKind kind, int target, String gameCode,
        GameDifficulty gameLevel, UUID productId, String productName, BigDecimal minOrderUsd, int progress,
        boolean isCompleted, boolean isAvailable) {
}
