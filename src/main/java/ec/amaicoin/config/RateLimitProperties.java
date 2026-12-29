package ec.amaicoin.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Cuántas veces se puede llamar. Los cuatro primeros son por IP, que comparten quienes usan la misma red Wi-Fi:
 * {@code publicRequestsPerMinute} cuenta las rutas sin JWT, también renovar la sesión. Los tres siguientes son por cuenta.
 * {@code simultaneousUploads} es cuántos archivos recibe el servidor a la vez, entre todos; cada cuenta, dos como mucho.
 */
@ConfigurationProperties("amaicoin.rate-limit")
public record RateLimitProperties(int loginsPerMinute, int linksPerHour, int guestOrdersPerHour,
        int publicRequestsPerMinute, int requestsPerMinute, int codesPerHour, int receiptsPerHour,
        int simultaneousUploads) {
}
