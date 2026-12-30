package ec.amaicoin.db.api.gamification;

import java.util.UUID;

/** El premio que sorteó la base. Resultado de {@code fn_spin_roulette}. Sin {@code productId}, no ganó nada. */
public record SpinRow(UUID prizeId, String prizeLabel, String prizeTier, UUID productId, int quantity,
        boolean usedFreeSpin, int dailyStreak) {
}
