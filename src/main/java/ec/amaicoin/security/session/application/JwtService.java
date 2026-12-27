package ec.amaicoin.security.session.application;

import ec.amaicoin.config.JwtConfig;
import ec.amaicoin.config.JwtProperties;
import ec.amaicoin.domain.entity.security.AppUser;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/** El JWT de acceso. Lleva solo identificadores y el rol: cualquiera que lo tenga puede leerlo. */
@Service
public class JwtService {

    private final JwtEncoder encoder;
    private final Duration duracion;

    public JwtService(JwtEncoder encoder, JwtProperties propiedades) {
        this.encoder = encoder;
        this.duracion = propiedades.ttl();
    }

    public String issue(AppUser user, UUID familyId) {
        Instant ahora = Instant.now();
        JwtClaimsSet datos = JwtClaimsSet.builder()
                .issuer(JwtConfig.ISSUER)
                .audience(List.of(JwtConfig.AUDIENCE))
                .subject(user.getId().toString())
                .claim(JwtConfig.ROLE, user.getRole().name())
                .claim(JwtConfig.SESSION, familyId.toString())
                .issuedAt(ahora)
                .expiresAt(ahora.plus(duracion))
                .build();
        return encoder.encode(JwtEncoderParameters.from(datos)).getTokenValue();
    }

    public Duration ttl() {
        return duracion;
    }
}
