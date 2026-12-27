package ec.amaicoin.security.session.application;

import ec.amaicoin.domain.enums.UserRole;
import java.time.Duration;
import java.util.UUID;

/** Lo que recibe el dispositivo al ingresar o al renovar. El refresh token solo se conoce en este momento. */
public record OpenedSession(String accessToken, Duration accessTtl, String refreshToken, Duration refreshTtl,
        UUID userId, UserRole role, String fullName, String displayName) {

    /** Sin los tokens, por si termina en un registro. */
    @Override
    public String toString() {
        return "OpenedSession[userId=" + userId + "]";
    }
}
