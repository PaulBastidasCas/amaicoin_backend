package ec.amaicoin.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** La cookie del refresh token. Solo en desarrollo viaja sin HTTPS. */
@ConfigurationProperties("amaicoin.session")
public record SessionProperties(String cookieName, boolean cookieSecure) {
}
