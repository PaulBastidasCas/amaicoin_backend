package ec.amaicoin.db.actor;

import ec.amaicoin.config.JwtConfig;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/** Quién está actuando y desde qué sesión: salen del JWT. Vacíos para un invitado o una tarea programada. */
@Component
public class ActorProvider {

    /**
     * @throws IllegalStateException si hay una sesión cuyo usuario no es un identificador: es un error del backend, y
     *         no se trata como una petición anónima
     */
    public Optional<UUID> current() {
        Authentication sesion = SecurityContextHolder.getContext().getAuthentication();
        if (sesion == null || !sesion.isAuthenticated() || sesion instanceof AnonymousAuthenticationToken) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(sesion.getName()));
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("El usuario de la sesión no es un identificador válido", ex);
        }
    }

    /**
     * La familia de la sesión con la que llama: no cambia al renovarla. Lo que se confirma, como el PIN, vale solo en ella
     * (RF-AUT-05.7).
     */
    public Optional<UUID> session() {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken sesion) {
            return Optional.ofNullable(sesion.getToken().getClaimAsString(JwtConfig.SESSION)).map(UUID::fromString);
        }
        return Optional.empty();
    }
}
