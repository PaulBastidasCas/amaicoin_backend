package ec.amaicoin.security.session.application;

import ec.amaicoin.db.actor.TransactionActor;
import ec.amaicoin.db.api.CommonDb;
import ec.amaicoin.db.api.security.SecurityDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.security.AppUser;
import ec.amaicoin.domain.entity.security.UserSession;
import ec.amaicoin.domain.repository.security.AppUserRepository;
import ec.amaicoin.domain.repository.security.UserSessionRepository;
import ec.amaicoin.security.session.infrastructure.RefreshToken;
import ec.amaicoin.web.support.ClientInfo;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Las sesiones por dispositivo (RF-AUT-04). El refresh token cambia en cada uso. Todas las que salen de un mismo ingreso
 * forman una familia, y en cada familia hay como mucho una abierta.
 */
@Service
public class SessionService {

    private static final Logger log = LoggerFactory.getLogger(SessionService.class);

    /** Lo que se pide; la base lo recorta a session_refresh_days y a session_absolute_days. */
    private static final Duration SIN_RECORTAR = Duration.ofDays(365);

    private final SecurityDb db;
    private final CommonDb comun;
    private final TransactionActor actor;
    private final UserSessionRepository sesiones;
    private final AppUserRepository usuarios;
    private final JwtService jwt;

    public SessionService(SecurityDb db, CommonDb comun, TransactionActor actor, UserSessionRepository sesiones, AppUserRepository usuarios,
            JwtService jwt) {
        this.db = db;
        this.comun = comun;
        this.actor = actor;
        this.sesiones = sesiones;
        this.usuarios = usuarios;
        this.jwt = jwt;
    }

    /**
     * Abre la sesión de un ingreso recién registrado, en su misma transacción y con el usuario ya declarado como actor.
     * Si llegó al máximo de dispositivos, cierra la que lleva más tiempo sin usarse.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public OpenedSession open(UUID userId, long loginAttemptId, ClientInfo cliente) {
        OffsetDateTime ahora = comun.now();
        AppUser usuario = usuarios.findById(userId).orElseThrow();
        List<UserSession> abiertas = sesiones.findOpen(userId, ahora);
        int sobran = abiertas.size() - comun.intSetting("session_max_per_user") + 1;
        abiertas.stream().limit(Math.max(sobran, 0)).forEach(sesion -> sesion.revoke("SESSION_LIMIT", ahora));

        String token = RefreshToken.create();
        UserSession nueva = sesiones.save(UserSession.open(userId, loginAttemptId, RefreshToken.hash(token),
                ahora.plus(SIN_RECORTAR), cliente.ip(), cliente.userAgent()));
        return entregar(usuario, nueva, token, ahora);
    }

    /**
     * Cambia un refresh token por otro. Uno ya cambiado todavía sirve durante session_rotation_grace_seconds, por si la
     * respuesta anterior se perdió; pasado ese plazo, alguien lo copió y se cierra la sesión.
     *
     * @return vacío si hay que volver a ingresar. No lanza un error: desharía el cierre de la sesión copiada
     */
    @DbRetry
    @Transactional
    public Optional<OpenedSession> refresh(String token, ClientInfo cliente) {
        Optional<SecurityDb.SessionOwner> duena = db.sessionLookup(RefreshToken.hash(token));
        if (duena.isEmpty()) {
            return Optional.empty();
        }
        UUID userId = duena.get().userId();
        actor.declare(userId);
        OffsetDateTime ahora = comun.now();
        UserSession presentada = sesiones.findById(duena.get().sessionId()).orElseThrow();
        Optional<UserSession> abierta = sesiones.findOpenInFamily(presentada.getFamilyId());

        if (presentada.getRotatedAt() != null && fueraDelMargen(presentada.getRotatedAt(), ahora)) {
            abierta.ifPresent(sesion -> {
                sesion.revoke("TOKEN_REUSE", ahora);
                log.warn("Refresh token reutilizado: se cerró la sesión del usuario {}", userId);
            });
            return Optional.empty();
        }
        Optional<AppUser> usuario = usuarios.findById(userId).filter(AppUser::isActive);
        if (usuario.isEmpty() || abierta.isEmpty() || !abierta.get().getExpiresAt().isAfter(ahora)) {
            return Optional.empty();
        }
        String nuevoToken = RefreshToken.create();
        UserSession nueva = sesiones.save(abierta.get().rotate(RefreshToken.hash(nuevoToken), ahora.plus(SIN_RECORTAR),
                cliente.ip(), cliente.userAgent(), ahora));
        return Optional.of(entregar(usuario.get(), nueva, nuevoToken, ahora));
    }

    /** Cierra la sesión de este dispositivo. Si ya estaba cerrada, no pasa nada. */
    @DbRetry
    @Transactional
    public void close(String token) {
        db.sessionLookup(RefreshToken.hash(token)).ifPresent(duena -> {
            actor.declare(duena.userId());
            OffsetDateTime ahora = comun.now();
            UserSession presentada = sesiones.findById(duena.sessionId()).orElseThrow();
            sesiones.findOpenInFamily(presentada.getFamilyId()).ifPresent(sesion -> sesion.revoke("LOGOUT", ahora));
        });
    }

    /** Cierra todas las sesiones del usuario, también la de este dispositivo. Un JWT ya emitido vale hasta que vence. */
    @DbRetry
    @Transactional
    public void closeAll(UUID userId) {
        OffsetDateTime ahora = comun.now();
        sesiones.findOpen(userId, ahora).forEach(sesion -> sesion.revoke("LOGOUT_ALL", ahora));
    }

    @DbRetry
    @Transactional(readOnly = true)
    public List<SessionSummary> list(UUID userId, UUID currentFamily) {
        return sesiones.findOpen(userId, comun.now()).stream()
                .map(sesion -> new SessionSummary(sesion.getUserAgent(), sesion.getIp(), sesion.getFamilyStartedAt(),
                        sesion.getCreatedAt(), sesion.getFamilyId().equals(currentFamily)))
                .toList();
    }

    private boolean fueraDelMargen(OffsetDateTime rotada, OffsetDateTime ahora) {
        return rotada.plusSeconds(comun.intSetting("session_rotation_grace_seconds")).isBefore(ahora);
    }

    private OpenedSession entregar(AppUser usuario, UserSession sesion, String token, OffsetDateTime ahora) {
        return new OpenedSession(jwt.issue(usuario, sesion.getFamilyId()), jwt.ttl(), token,
                Duration.between(ahora, sesion.getExpiresAt()), usuario.getId(), usuario.getRole(),
                usuario.getFullName(), usuario.getDisplayName());
    }
}
