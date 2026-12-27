package ec.amaicoin.security.session.infrastructure;

import ec.amaicoin.config.SessionProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.Optional;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.util.WebUtils;

/**
 * La cookie del refresh token: JavaScript no la lee, solo viaja a las rutas de ingreso y, sin atributo Domain, solo al
 * host de la API.
 */
@Component
public class RefreshCookie {

    private static final String RUTA = "/api/auth";

    private final SessionProperties propiedades;

    public RefreshCookie(SessionProperties propiedades) {
        this.propiedades = propiedades;
    }

    public Optional<String> read(HttpServletRequest request) {
        Cookie cookie = WebUtils.getCookie(request, propiedades.cookieName());
        return Optional.ofNullable(cookie).map(Cookie::getValue).filter(StringUtils::hasText);
    }

    public String write(String token, Duration duracion) {
        return cookie(token, duracion);
    }

    /** La borra del navegador. */
    public String clear() {
        return cookie("", Duration.ZERO);
    }

    private String cookie(String valor, Duration duracion) {
        return ResponseCookie.from(propiedades.cookieName(), valor)
                .httpOnly(true).secure(propiedades.cookieSecure()).sameSite("Strict").path(RUTA).maxAge(duracion)
                .build().toString();
    }
}
