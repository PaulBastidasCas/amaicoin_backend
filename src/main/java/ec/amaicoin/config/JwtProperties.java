package ec.amaicoin.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Claves en PEM (PKCS#8 y X.509) y duración del JWT de acceso. Sin claves, solo arranca si se permite crearlas. */
@ConfigurationProperties("amaicoin.jwt")
public record JwtProperties(String privateKey, String publicKey, Duration ttl, boolean generateIfMissing) {
}
