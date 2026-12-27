package ec.amaicoin.security.session.api;

import ec.amaicoin.security.session.application.OpenedSession;
import ec.amaicoin.security.session.infrastructure.RefreshCookie;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/** Entrega una sesión: el JWT en el cuerpo y el refresh token en la cookie. */
@Component
public class SessionResponder {

    private final RefreshCookie cookie;

    public SessionResponder(RefreshCookie cookie) {
        this.cookie = cookie;
    }

    public ResponseEntity<SessionResponse> deliver(OpenedSession sesion) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.write(sesion.refreshToken(), sesion.refreshTtl()))
                .cacheControl(CacheControl.noStore())
                .body(SessionResponse.of(sesion));
    }
}
