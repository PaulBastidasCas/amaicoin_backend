package ec.amaicoin.security.session.api;

import ec.amaicoin.domain.enums.UserRole;
import ec.amaicoin.security.session.application.OpenedSession;
import java.util.UUID;

/** Lo que recibe la PWA al ingresar o renovar. El refresh token no va aquí: viaja solo en la cookie. */
public record SessionResponse(String accessToken, long expiresInSeconds, User user) {

    public record User(UUID id, UserRole role, String fullName, String displayName) {
    }

    static SessionResponse of(OpenedSession sesion) {
        return new SessionResponse(sesion.accessToken(), sesion.accessTtl().toSeconds(),
                new User(sesion.userId(), sesion.role(), sesion.fullName(), sesion.displayName()));
    }
}
