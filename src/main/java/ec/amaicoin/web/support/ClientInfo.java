package ec.amaicoin.web.support;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;

/** Desde dónde llega la petición. En producción, la IP sale de las cabeceras del proxy (application-prod.yml). */
public record ClientInfo(String ip, String userAgent) {

    public static ClientInfo of(HttpServletRequest request) {
        String ip = request.getRemoteAddr();
        int zona = ip.indexOf('%');                                  // fe80::1%eth0: PostgreSQL no admite la zona
        return new ClientInfo(zona < 0 ? ip : ip.substring(0, zona), request.getHeader(HttpHeaders.USER_AGENT));
    }
}
