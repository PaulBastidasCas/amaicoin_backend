package ec.amaicoin.security.audit.application;

import ec.amaicoin.domain.view.security.AdminSecurityOverviewView;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Una cuenta que conviene mirar: con la contraseña o el PIN bloqueados, con fallos en 24 horas o con eventos de seguridad en
 * 30 días. {@code lockCount} son todas las veces que se ha bloqueado.
 */
public record SecurityAccount(UUID userId, String email, String publicName, int passwordFailures,
        boolean passwordLocked, OffsetDateTime passwordLockedUntil, int pinFailures, boolean pinLocked,
        OffsetDateTime pinLockedAt, int lockCount, long failuresLast24Hours, long eventsLast30Days,
        long openSessions) {

    static SecurityAccount of(AdminSecurityOverviewView v) {
        return new SecurityAccount(v.getUserId(), v.getEmail(), v.getPublicName(), cero(v.getPasswordFailedCount()),
                Boolean.TRUE.equals(v.isPasswordLocked()), v.getPasswordLockedUntil(), cero(v.getPinFailedCount()),
                Boolean.TRUE.equals(v.isPinLocked()), v.getPinLockedAt(), cero(v.getLockCount()), v.getFailures24h(),
                v.getSecurityEvents30d(), v.getOpenSessions());
    }

    /** Quien nunca tuvo contraseña ni PIN no tiene contadores. */
    private static int cero(Integer cuenta) {
        return cuenta == null ? 0 : cuenta;
    }
}
