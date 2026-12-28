package ec.amaicoin.domain.repository.security;

import ec.amaicoin.domain.entity.security.AppUser;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;

/** Sin {@code save}: los cambios de una cuenta leída en la transacción se guardan con {@code flush} o al confirmar. */
public interface AppUserRepository extends ReadOnlyRepository<AppUser, UUID> {

    /** Envía ya lo pendiente a la base. */
    void flush();
}
