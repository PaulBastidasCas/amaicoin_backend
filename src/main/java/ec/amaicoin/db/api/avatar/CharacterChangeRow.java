package ec.amaicoin.db.api.avatar;

import java.math.BigDecimal;

/**
 * Cómo quedó un cambio de personaje. Resultado de {@code fn_change_character}. {@code characterChanges} cuenta los que ha
 * hecho entre personajes iniciales.
 */
public record CharacterChangeRow(String characterKey, BigDecimal paidTc, BigDecimal balance, int characterChanges) {
}
