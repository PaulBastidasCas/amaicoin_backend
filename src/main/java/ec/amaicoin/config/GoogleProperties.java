package ec.amaicoin.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** El cliente OAuth de la PWA y la dirección de las claves públicas con las que Google firma. */
@ConfigurationProperties("amaicoin.google")
public record GoogleProperties(String clientId, String jwkSetUri) {
}
