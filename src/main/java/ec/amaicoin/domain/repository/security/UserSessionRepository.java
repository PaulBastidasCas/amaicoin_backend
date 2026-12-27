package ec.amaicoin.domain.repository.security;

import ec.amaicoin.domain.entity.security.UserSession;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;

/** Se usa por el canal de administración: el común no puede ni leer las sesiones. */
public interface UserSessionRepository
        extends ReadOnlyRepository<UserSession, UUID>, SavingRepository<UserSession> {

    /** Las sesiones abiertas de un usuario, primero la usada hace más tiempo. */
    @Query("""
            select s from UserSession s
             where s.userId = :userId and s.revokedAt is null and s.rotatedAt is null and s.expiresAt > :now
             order by coalesce(s.lastUsedAt, s.createdAt)""")
    List<UserSession> findOpen(UUID userId, OffsetDateTime now);

    /** La única que puede estar abierta entre las que salieron de un mismo ingreso; puede estar vencida. */
    @Query("select s from UserSession s where s.familyId = :familyId and s.rotatedAt is null and s.revokedAt is null")
    Optional<UserSession> findOpenInFamily(UUID familyId);
}
