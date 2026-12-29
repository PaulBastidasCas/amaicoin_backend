package ec.amaicoin.config;

import java.util.List;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Dónde vive la PWA: los enlaces de los correos y el único origen que puede llamar a la API. Con una barra al final, el
 * navegador no reconocería el origen y los enlaces saldrían mal: se quita. Un origen con ruta o con comodín no arranca.
 */
@ConfigurationProperties("amaicoin.web")
public record WebProperties(String publicUrl, List<String> allowedOrigins) {

    private static final Pattern ORIGEN = Pattern.compile("https?://[^/\\s*]+");

    public WebProperties {
        publicUrl = sinBarraFinal(publicUrl);
        allowedOrigins = allowedOrigins.stream().map(WebProperties::sinBarraFinal).toList();
        for (String origen : allowedOrigins) {
            if (!ORIGEN.matcher(origen).matches()) {
                throw new IllegalArgumentException(
                        "CORS_ALLOWED_ORIGINS debe ser como https://app.midominio.com, sin ruta ni comodines: " + origen);
            }
        }
    }

    private static String sinBarraFinal(String direccion) {
        return direccion.strip().replaceAll("/+$", "");
    }
}
