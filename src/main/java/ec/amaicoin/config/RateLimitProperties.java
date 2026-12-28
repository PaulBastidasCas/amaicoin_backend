package ec.amaicoin.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Cuántas veces se puede llamar. Los tres primeros son por IP, que comparten quienes usan la misma red Wi-Fi.
 * {@code requestsPerMinute} es por IP en las rutas sin JWT y por cuenta en las demás; los dos últimos, por cuenta.
 */
@ConfigurationProperties("amaicoin.rate-limit")
public record RateLimitProperties(int loginsPerMinute, int linksPerHour, int guestOrdersPerHour,
        int requestsPerMinute, int codesPerHour, int receiptsPerHour) {
}
