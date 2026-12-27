package ec.amaicoin.domain.repository.security;

import ec.amaicoin.domain.entity.security.UserSession;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;

/** Se usa por el canal de administración: el común no puede ni leer las sesiones. */
public interface UserSessionRepository extends ReadOnlyRepository<UserSession, UUID> {

    UserSession save(UserSession session);

    /** Envía a la base lo pendiente. Al renovar, va entre rotar la sesión anterior y guardar la nueva. */
    void flush();

    /** Las sesiones abiertas de un usuario, primero la usada hace más tiempo. */
    @Query("""
            select s from UserSession s
             where s.userId = :userId and s.revokedAt is null and s.rotatedAt is null and s.expiresAt > :now
             order by coalesce(s.lastUsedAt, s.createdAt)""")
    List<UserSession> findOpen(UUID userId, OffsetDateTime now);

    /** Las que se cierran juntas si alguien reutiliza un token robado. */
    List<UserSession> findByFamilyIdAndRevokedAtIsNull(UUID familyId);
}
