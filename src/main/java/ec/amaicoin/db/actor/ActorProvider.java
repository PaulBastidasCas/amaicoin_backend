package ec.amaicoin.db.actor;

import java.util.Optional;
import java.util.UUID;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Quién está actuando: el usuario del JWT. Vacío para un invitado o una tarea programada. */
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
}
