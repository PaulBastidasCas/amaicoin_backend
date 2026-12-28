package ec.amaicoin.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Cuántas veces puede llamar cada IP. Quienes comparten una red Wi-Fi comparten también la IP. {@code codesPerHour} es por
 * estudiante.
 */
@ConfigurationProperties("amaicoin.rate-limit")
public record RateLimitProperties(int loginsPerMinute, int linksPerHour, int guestOrdersPerHour,
        int requestsPerMinute, int codesPerHour) {
}
