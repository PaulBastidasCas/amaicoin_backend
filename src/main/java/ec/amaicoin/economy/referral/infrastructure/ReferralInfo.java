package ec.amaicoin.economy.referral.infrastructure;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * El programa de referidos para un estudiante. {@code enterCodeUntil} viene solo si todavía puede ingresar el código de
 * quien lo invitó, y {@code invitedBy}, solo si ya lo ingresó. {@code minOrderUsd} es la primera compra con dinero que
 * premia a los dos con {@code bonusTc}.
 */
public record ReferralInfo(String referralCode, boolean enabled, BigDecimal bonusTc, BigDecimal minOrderUsd,
        OffsetDateTime enterCodeUntil, String invitedBy, boolean welcomeBonusPaid, int rewardsThisMonth,
        int maxRewardsPerMonth, BigDecimal totalEarnedTc) {
}
