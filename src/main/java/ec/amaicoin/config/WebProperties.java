package ec.amaicoin.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Dónde vive la PWA: los enlaces de los correos y el único origen que puede llamar a la API. */
@ConfigurationProperties("amaicoin.web")
public record WebProperties(String publicUrl, List<String> allowedOrigins) {
}
