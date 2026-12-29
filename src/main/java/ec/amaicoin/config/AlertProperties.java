package ec.amaicoin.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** A quién se avisa si algo falla en el servidor. Vacío, los fallos quedan solo en el registro. */
@ConfigurationProperties("amaicoin.alerts")
public record AlertProperties(String email) {
}
