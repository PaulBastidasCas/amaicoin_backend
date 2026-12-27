package ec.amaicoin.security.session.api;

import ec.amaicoin.security.session.application.OpenedSession;
import ec.amaicoin.security.session.application.SessionService;
import ec.amaicoin.security.session.application.SessionSummary;
import ec.amaicoin.security.session.infrastructure.RefreshCookie;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.ClientInfo;
import ec.amaicoin.web.support.CurrentSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SessionController {

    private final SessionService sesiones;
    private final RefreshCookie cookie;
    private final SessionResponder respuesta;

    public SessionController(SessionService sesiones, RefreshCookie cookie, SessionResponder respuesta) {
        this.sesiones = sesiones;
        this.cookie = cookie;
        this.respuesta = respuesta;
    }

    @PostMapping("/api/auth/refresh")
    public ResponseEntity<SessionResponse> refresh(HttpServletRequest request, HttpServletResponse response) {
        Optional<OpenedSession> renovada = cookie.read(request)
                .flatMap(token -> sesiones.refresh(token, ClientInfo.of(request)));
        if (renovada.isEmpty()) {
            response.addHeader(HttpHeaders.SET_COOKIE, cookie.clear());
            throw new ApiException(HttpStatus.UNAUTHORIZED, "SESSION_EXPIRED", "Tu sesión terminó: vuelve a ingresar");
        }
        return respuesta.deliver(renovada.get());
    }

    @PostMapping("/api/auth/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        cookie.read(request).ifPresent(sesiones::close);
        return cerrada();
    }

    @GetMapping("/api/account/sessions")
    public List<SessionSummary> list(JwtAuthenticationToken sesion) {
        CurrentSession actual = CurrentSession.of(sesion);
        return sesiones.list(actual.userId(), actual.familyId());
    }

    @DeleteMapping("/api/account/sessions")
    public ResponseEntity<Void> closeAll(JwtAuthenticationToken sesion) {
        sesiones.closeAll(CurrentSession.of(sesion).userId());
        return cerrada();
    }

    private ResponseEntity<Void> cerrada() {
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie.clear()).build();
    }
}
