package ec.amaicoin.security.auth.infrastructure;

import ec.amaicoin.config.GoogleProperties;
import ec.amaicoin.web.error.ApiException;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

/** Comprueba el ID token de Google: firma, emisor, audiencia (nuestro cliente OAuth) y vigencia. */
@Component
public class GoogleIdTokenVerifier {

    private static final Logger log = LoggerFactory.getLogger(GoogleIdTokenVerifier.class);
    private static final Set<String> EMISORES = Set.of("https://accounts.google.com", "accounts.google.com");
    private static final Duration ESPERA = Duration.ofSeconds(3);

    private final NimbusJwtDecoder decoder;

    public GoogleIdTokenVerifier(GoogleProperties google) {
        if (!StringUtils.hasText(google.clientId())) {
            log.warn("Sin GOOGLE_CLIENT_ID no se puede ingresar con Google");
        }
        SimpleClientHttpRequestFactory http = new SimpleClientHttpRequestFactory();
        http.setConnectTimeout(ESPERA);
        http.setReadTimeout(ESPERA);
        this.decoder = NimbusJwtDecoder.withJwkSetUri(google.jwkSetUri())
                .jwsAlgorithm(SignatureAlgorithm.RS256).restOperations(new RestTemplate(http)).build();

        JwtTimestampValidator vigencia = new JwtTimestampValidator();
        vigencia.setAllowEmptyExpiryClaim(false);
        this.decoder.setJwtValidator(JwtValidators.createDefaultWithValidators(List.of(
                vigencia,
                new JwtClaimValidator<String>(JwtClaimNames.ISS, iss -> iss != null && EMISORES.contains(iss)),
                new JwtClaimValidator<List<String>>(JwtClaimNames.AUD, aud -> aud != null
                        && StringUtils.hasText(google.clientId()) && aud.contains(google.clientId())))));
    }

    public GoogleIdentity verify(String idToken) {
        try {
            Jwt datos = decoder.decode(idToken);
            return new GoogleIdentity(datos.getSubject(), datos.getClaimAsString("email"),
                    Boolean.parseBoolean(datos.getClaimAsString("email_verified")), datos.getClaimAsString("name"),
                    datos.getClaimAsString("hd"));
        } catch (BadJwtException ex) {
            log.debug("ID token de Google rechazado: {}", ex.getMessage());
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_GOOGLE_TOKEN",
                    "No pudimos comprobar tu cuenta de Google: inténtalo de nuevo");
        } catch (JwtException ex) {
            log.warn("No se pudieron leer las claves públicas de Google", ex);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "GOOGLE_UNAVAILABLE",
                    "Google no responde: inténtalo en un momento");
        }
    }
}
