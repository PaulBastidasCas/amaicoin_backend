package ec.amaicoin.economy.pass.infrastructure;

import java.math.BigDecimal;

/**
 * Cuántos estudiantes completaron un nivel, y cuántos de ellos con el Pase comprado. {@code reachedPct}: de cada 100 que
 * empezaron la temporada.
 */
public record LevelReach(int level, int missionsRequired, long reached, long reachedPremium, BigDecimal reachedPct) {
}
