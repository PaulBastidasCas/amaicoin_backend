package ec.amaicoin.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Cuánto se recuerda en memoria lo que es igual para todos. Con 0 no se recuerda nada. */
@ConfigurationProperties("amaicoin.public-cache")
public record PublicCacheProperties(@DefaultValue("5s") Duration ttl) {
}
