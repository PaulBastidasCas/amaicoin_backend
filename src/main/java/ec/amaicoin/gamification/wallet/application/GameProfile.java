package ec.amaicoin.gamification.wallet.application;

import ec.amaicoin.domain.view.gamification.UserGameProfileView;
import java.time.OffsetDateTime;

/**
 * El perfil del estudiante. {@code cashSuspendedUntil} y {@code deunaSuspendedUntil} vienen solo si no puede pagar así por
 * ahora.
 */
public record GameProfile(String publicName, String referralCode, int spins, int dailyStreak, int bestStreak,
        boolean freeSpinAvailable, int weeklyPoints, OffsetDateTime memberUntil, int freeCharacterChanges,
        int characterCredits, int missedPickups, OffsetDateTime cashSuspendedUntil, int fakeReceipts,
        OffsetDateTime deunaSuspendedUntil) {

    static GameProfile of(UserGameProfileView v) {
        return new GameProfile(v.getPublicName(), v.getReferralCode(), v.getSpinsCount(), v.getDailyStreak(),
                v.getBestStreak(), v.isFreeSpinAvailable(), v.getWeeklyPoints(), v.getMemberUntil(),
                v.getFreeCharacterChanges(), v.getCharacterCredits(), v.getMissedPickups(), v.getCashSuspendedUntil(),
                v.getFakeReceipts(), v.getDeunaSuspendedUntil());
    }
}
