package ec.amaicoin.web.support;

import ec.amaicoin.config.JwtConfig;
import java.util.UUID;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Quién llama y desde cuál de sus sesiones. Sale del JWT, nunca de los datos de la petición. */
public record CurrentSession(UUID userId, UUID familyId) {

    public static CurrentSession of(JwtAuthenticationToken sesion) {
        return new CurrentSession(UUID.fromString(sesion.getName()),
                UUID.fromString(sesion.getToken().getClaimAsString(JwtConfig.SESSION)));
    }
}
