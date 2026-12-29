package ec.amaicoin.security.auth.infrastructure;

import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.jwk.source.RateLimitReachedException;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import ec.amaicoin.config.GoogleProperties;
import ec.amaicoin.web.error.ApiException;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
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

/**
 * Comprueba el ID token de Google: firma, emisor, audiencia (nuestro cliente OAuth), vigencia y que sea de ahora. Google los da
 * por una hora: uno guardado no debe servir para decir que alguien acaba de ingresar (RF-AUT-02.13).
 */
@Component
public class GoogleIdTokenVerifier {

    private static final Logger log = LoggerFactory.getLogger(GoogleIdTokenVerifier.class);
    private static final Set<String> EMISORES = Set.of("https://accounts.google.com", "accounts.google.com");
    private static final int ESPERA = 3_000;                     // milisegundos
    private static final Duration RECIENTE = Duration.ofMinutes(10);

    private final NimbusJwtDecoder decoder;

    public GoogleIdTokenVerifier(GoogleProperties google) {
        if (!StringUtils.hasText(google.clientId())) {
            log.warn("Sin GOOGLE_CLIENT_ID no se puede ingresar con Google");
        }
        // Guarda las claves 5 minutos. Ante una desconocida las vuelve a pedir, pero no más de dos veces cada 30 segundos:
        // así, quien envíe tokens inventados no hace que el backend llame a Google en cada intento.
        JWKSource<SecurityContext> claves = JWKSourceBuilder.create(direccion(google.jwkSetUri()),
                new DefaultResourceRetriever(ESPERA, ESPERA, JWKSourceBuilder.DEFAULT_HTTP_SIZE_LIMIT))
                .refreshAheadCache(false).build();
        this.decoder = NimbusJwtDecoder.withJwkSource(claves).jwsAlgorithm(SignatureAlgorithm.RS256).build();

        JwtTimestampValidator vigencia = new JwtTimestampValidator();
        vigencia.setAllowEmptyExpiryClaim(false);
        this.decoder.setJwtValidator(JwtValidators.createDefaultWithValidators(List.of(
                vigencia,
                new JwtClaimValidator<Instant>(JwtClaimNames.IAT, iat -> iat != null && iat.isAfter(Instant.now().minus(RECIENTE))),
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
            if (!(ex.getCause() instanceof RateLimitReachedException)) {
                log.warn("No se pudieron leer las claves públicas de Google", ex);
            }
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "GOOGLE_UNAVAILABLE",
                    "Google no responde: inténtalo en un momento");
        }
    }

    private static URL direccion(String uri) {
        try {
            return URI.create(uri).toURL();
        } catch (MalformedURLException ex) {
            throw new IllegalArgumentException("amaicoin.google.jwk-set-uri no es una dirección web: " + uri, ex);
        }
    }
}
