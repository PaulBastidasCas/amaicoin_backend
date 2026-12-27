package ec.amaicoin.db.api;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Un método por cada función de la base que usa el backend. Se llaman dentro de una transacción: así van por su canal y
 * con su actor, y comparten la conexión con JPA.
 */
@Component
public class DbApi {

    /** {@code userId} viene vacío si {@code status} no es OK. */
    public record GoogleLogin(String status, UUID userId, long loginAttemptId) {
    }

    public record SessionOwner(UUID sessionId, UUID userId) {
    }

    private final JdbcTemplate jdbc;

    public DbApi(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** La hora de la base. Los plazos se miden con ella y no con la de cada servidor. */
    public OffsetDateTime now() {
        return jdbc.queryForObject("SELECT clock_timestamp()", OffsetDateTime.class);
    }

    /** Un parámetro entero de app_settings. */
    public int intSetting(String clave) {
        return jdbc.queryForObject("SELECT fn_setting_int(?)", Integer.class, clave);
    }

    /** Crea, une o reconoce la cuenta y registra el intento, también si lo rechaza: por eso no lanza un error. */
    public GoogleLogin authGoogleLogin(String googleSub, String email, boolean emailVerified, String fullName,
            String hostedDomain, String ip, String userAgent) {
        return DbCall.of("fn_auth_google_login")
                .with("p_google_sub", googleSub)
                .with("p_email", email)
                .with("p_email_verified", emailVerified)
                .with("p_full_name", fullName)
                .withOptional("p_hosted_domain", hostedDomain)
                .withInet("p_ip", ip)
                .withOptional("p_user_agent", userAgent)
                .one(jdbc, (fila, n) -> new GoogleLogin(fila.getString("status"),
                        fila.getObject("user_id", UUID.class), fila.getLong("login_attempt_id")));
    }

    /** De quién es un refresh token. Hasta el fin de la transacción, nadie más puede renovar esa sesión. */
    public Optional<SessionOwner> sessionLookup(String refreshHash) {
        SessionOwner sesion = DbCall.of("fn_session_lookup").with("p_refresh_hash", refreshHash)
                .one(jdbc, (fila, n) -> new SessionOwner(fila.getObject("id", UUID.class),
                        fila.getObject("user_id", UUID.class)));
        return sesion.sessionId() == null ? Optional.empty() : Optional.of(sesion);
    }
}
