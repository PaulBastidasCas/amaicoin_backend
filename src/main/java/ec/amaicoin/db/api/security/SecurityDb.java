package ec.amaicoin.db.api.security;

import ec.amaicoin.db.api.DbCall;
import ec.amaicoin.domain.enums.AuthTokenPurpose;
import ec.amaicoin.domain.enums.UserRole;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Las funciones de la base que usa seguridad: ingresos, enlaces, PIN, sesiones y cuentas. */
@Component
public class SecurityDb {

    /** {@code userId} viene vacío si {@code status} no es OK. */
    public record GoogleLogin(String status, UUID userId, long loginAttemptId) {
    }

    public record SessionOwner(UUID sessionId, UUID userId) {
    }

    /** El hash viene solo si {@code status} es OK. */
    public record PasswordMaterial(String status, UUID userId, String hash) {
    }

    /** Un enlace de un solo uso recién emitido. El token no se puede volver a leer. */
    public record IssuedLink(UUID userId, String token) {
    }

    /** {@code stepUpUntil} viene vacío si la confirmación ya venció. */
    public record PinSecurity(boolean hasPin, boolean pinLocked, OffsetDateTime stepUpUntil) {
    }

    /** El hash viene solo si {@code status} es OK. */
    public record PinMaterial(String status, String hash) {
    }

    /** {@code unlockToken} viene solo en el fallo que bloquea el PIN. */
    public record PinFailure(int attemptsLeft, boolean locked, String unlockToken) {
    }

    private final JdbcTemplate jdbc;

    public SecurityDb(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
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

    /** Lo que hace falta para comparar una contraseña. */
    public PasswordMaterial authPasswordLoginMaterial(String email) {
        return DbCall.of("fn_auth_password_login_material").with("p_email", email)
                .one(jdbc, (fila, n) -> new PasswordMaterial(fila.getString("status"),
                        fila.getObject("user_id", UUID.class), fila.getString("password_hash")));
    }

    /** Cuenta el fallo y, si toca, bloquea. Devuelve el enlace de desbloqueo solo en el primer bloqueo de la serie. */
    public Optional<IssuedLink> authRegisterLoginFailure(String email, String reason, String ip, String userAgent) {
        return enlace(DbCall.of("fn_auth_register_login_failure").with("p_email", email).withInet("p_ip", ip)
                .withOptional("p_user_agent", userAgent).with("p_reason", reason), "unlock_token");
    }

    /** Registra un ingreso con la contraseña ya comprobada y devuelve el intento con el que se abre la sesión. */
    public long authRegisterLoginSuccess(UUID userId, String ip, String userAgent) {
        return DbCall.of("fn_auth_register_login_success").with("p_user_id", userId).withInet("p_ip", ip)
                .withOptional("p_user_agent", userAgent)
                .one(jdbc, (fila, n) -> fila.getLong("login_attempt_id"));
    }

    /** Vacío si el correo ya tiene una cuenta o pidió demasiados enlaces. */
    public Optional<IssuedLink> authRegisterLocal(String email, String fullName, String ip) {
        return enlace(DbCall.of("fn_auth_register_local").with("p_email", email).with("p_full_name", fullName)
                .withInet("p_ip", ip), "verify_token");
    }

    /** Vacío si no corresponde: sin cuenta, nada que desbloquear o demasiados enlaces. */
    public Optional<IssuedLink> authRequestLink(String email, AuthTokenPurpose purpose, String ip) {
        return enlace(DbCall.of("fn_auth_request_link").with("p_email", email)
                .withEnum("p_purpose", "auth_token_purpose_enum", purpose).withInet("p_ip", ip), "token");
    }

    public void authVerifyEmail(String token, String passwordHash) {
        DbCall.of("fn_auth_verify_email").with("p_token", token).with("p_password_hash", passwordHash).run(jdbc);
    }

    public void authUnlockAccount(String token) {
        DbCall.of("fn_auth_unlock_account").with("p_token", token).run(jdbc);
    }

    public void authResetPassword(String token, String passwordHash) {
        DbCall.of("fn_auth_reset_password").with("p_token", token).with("p_new_hash", passwordHash).run(jdbc);
    }

    /** Cierra las demás sesiones del usuario. Sin {@code keepSessionId}, también la de este dispositivo. */
    public void authChangePassword(UUID userId, String passwordHash, UUID keepSessionId) {
        DbCall.of("fn_auth_change_password").with("p_user_id", userId).with("p_new_hash", passwordHash)
                .withOptional("p_keep_session_id", keepSessionId).run(jdbc);
    }

    public void authLinkGoogle(UUID userId, String googleSub, String email, boolean emailVerified) {
        DbCall.of("fn_auth_link_google").with("p_user_id", userId).with("p_google_sub", googleSub)
                .with("p_email", email).with("p_email_verified", emailVerified).run(jdbc);
    }

    public UUID createUser(String email, String fullName, UserRole role) {
        return DbCall.of("fn_admin_create_user").with("p_email", email).with("p_full_name", fullName)
                .withEnum("p_role", "user_role_enum", role)
                .one(jdbc, (fila, n) -> fila.getObject("id", UUID.class));
    }

    public void setUserRole(UUID userId, UserRole role) {
        DbCall.of("fn_admin_set_user_role").with("p_user_id", userId).withEnum("p_role", "user_role_enum", role)
                .run(jdbc);
    }

    public void setUserActive(UUID userId, boolean active) {
        DbCall.of("fn_admin_set_user_active").with("p_user_id", userId).with("p_active", active).run(jdbc);
    }

    /** Desbloquea la contraseña y el PIN. */
    public void unlockCredentials(UUID userId) {
        DbCall.of("fn_admin_unlock_credentials").with("p_user_id", userId).run(jdbc);
    }

    /** Le quita el PIN a otro administrador que lo olvidó. */
    public void clearPin(UUID userId) {
        DbCall.of("fn_admin_clear_pin").with("p_user_id", userId).run(jdbc);
    }

    /** Levanta el bloqueo para pedir y las dos suspensiones de pago. */
    public void unblockUser(UUID userId) {
        DbCall.of("fn_unblock_user").with("p_user_id", userId).run(jdbc);
    }

    /** @param balanceNote cómo se liquidó su saldo; hace falta solo si le quedan monedas */
    public void anonymizeUser(UUID userId, String balanceNote) {
        DbCall.of("fn_anonymize_user").with("p_user_id", userId).withOptional("p_balance_note", balanceNote).run(jdbc);
    }

    public PinSecurity walletSecurityStatus(UUID userId) {
        return DbCall.of("fn_wallet_security_status").with("p_user_id", userId).list(jdbc, PinSecurity.class).getFirst();
    }

    public void authSetPin(UUID userId, String pinHash) {
        DbCall.of("fn_auth_set_pin").with("p_user_id", userId).with("p_pin_hash", pinHash).run(jdbc);
    }

    /** ¿La sesión del actor ingresó hace poco? Un ingreso en otro dispositivo no cuenta. */
    public boolean recentLogin() {
        return DbCall.of("fn_auth_my_recent_login").one(jdbc, (fila, n) -> fila.getBoolean(1));
    }

    /** Lo que hace falta para comparar el PIN. */
    public PinMaterial authPinMaterial(UUID userId) {
        return DbCall.of("fn_auth_pin_material").with("p_user_id", userId)
                .one(jdbc, (fila, n) -> new PinMaterial(fila.getString("status"), fila.getString("pin_hash")));
    }

    /** Cuenta el fallo y, si toca, bloquea y emite el enlace para definir otro PIN. */
    public PinFailure authRegisterPinFailure(UUID userId, String ip) {
        return DbCall.of("fn_auth_register_pin_failure").with("p_user_id", userId).withInet("p_ip", ip)
                .one(jdbc, (fila, n) -> new PinFailure(fila.getInt("attempts_left"), fila.getBoolean("locked"),
                        fila.getString("unlock_token")));
    }

    /** Devuelve hasta cuándo vale la confirmación. */
    public OffsetDateTime authRegisterPinSuccess(UUID userId) {
        return DbCall.of("fn_auth_register_pin_success").with("p_user_id", userId)
                .one(jdbc, (fila, n) -> fila.getObject(1, OffsetDateTime.class));
    }

    public void authResetPin(String token, String pinHash) {
        DbCall.of("fn_auth_reset_pin").with("p_token", token).with("p_new_hash", pinHash).run(jdbc);
    }

    private Optional<IssuedLink> enlace(DbCall llamada, String columna) {
        IssuedLink enlace = llamada.one(jdbc, (fila, n) -> new IssuedLink(fila.getObject("user_id", UUID.class),
                fila.getString(columna)));
        return enlace.token() == null ? Optional.empty() : Optional.of(enlace);
    }

    /** De quién es un refresh token. Hasta el fin de la transacción, nadie más puede renovar esa sesión. */
    public Optional<SessionOwner> sessionLookup(String refreshHash) {
        SessionOwner sesion = DbCall.of("fn_session_lookup").with("p_refresh_hash", refreshHash)
                .one(jdbc, (fila, n) -> new SessionOwner(fila.getObject("id", UUID.class),
                        fila.getObject("user_id", UUID.class)));
        return sesion.sessionId() == null ? Optional.empty() : Optional.of(sesion);
    }

    /** Borra hasta {@code limit} filas de cada tabla. Si devuelve {@code limit}, quedan más. */
    public int purgeSecurityData(int limit) {
        return DbCall.of("fn_purge_security_data").with("p_limit", limit).one(jdbc, (fila, n) -> fila.getInt(1));
    }

    /** Borra los datos de hasta {@code limit} cuentas que nadie confirmó, y dice de cuántas. */
    public int purgeUnverifiedAccounts(int limit) {
        return DbCall.of("fn_purge_unverified_accounts").with("p_limit", limit).one(jdbc, (fila, n) -> fila.getInt(1));
    }
}
