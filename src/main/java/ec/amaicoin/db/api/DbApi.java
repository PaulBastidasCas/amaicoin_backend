package ec.amaicoin.db.api;

import ec.amaicoin.domain.enums.AuthTokenPurpose;
import ec.amaicoin.domain.enums.PaymentMethod;
import ec.amaicoin.domain.enums.ReceiptClaimStatus;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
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

    /** El hash viene solo si {@code status} es OK. */
    public record PasswordMaterial(String status, UUID userId, String hash) {
    }

    /** Un enlace de un solo uso recién emitido. El token no se puede volver a leer. */
    public record IssuedLink(UUID userId, String token) {
    }

    public record CreatedOrder(UUID id, String qrToken, String receiptUrl) {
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

    /** @param at instante que se consulta; sin él, ahora */
    public List<ActiveCatalogRow> activeCatalog(UUID locationId, OffsetDateTime at) {
        return DbCall.of("fn_get_active_catalog").with("p_location_id", locationId).withOptional("p_at", at)
                .list(jdbc, ActiveCatalogRow.class);
    }

    public List<DigitalCatalogRow> digitalCatalog() {
        return DbCall.of("fn_get_digital_catalog").list(jdbc, DigitalCatalogRow.class);
    }

    /** Crea el pedido del actor, o de un invitado si no hay actor. Con una clave repetida devuelve el que ya existe. */
    public CreatedOrder createOrder(PaymentMethod method, String itemsJson, String requestKey, UUID scheduleId,
            LocalDate serviceDate, String receiptUrl, String receiptSha256) {
        return DbCall.of("fn_create_order")
                .withEnum("p_payment_method", "payment_method_enum", method)
                .withCast("p_items", "jsonb", itemsJson)
                .with("p_request_key", requestKey)
                .withOptional("p_schedule_id", scheduleId)
                .withOptional("p_service_date", serviceDate)
                .withOptional("p_receipt_image_url", receiptUrl)
                .withOptional("p_receipt_sha256", receiptSha256)
                .one(jdbc, (fila, n) -> new CreatedOrder(fila.getObject("id", UUID.class), fila.getString("qr_token"),
                        fila.getString("receipt_image_url")));
    }

    /** El pedido de un invitado, por el secreto de su QR. */
    public Optional<GuestOrderRow> guestOrder(String qrToken) {
        return DbCall.of("fn_guest_order").with("p_qr_token", qrToken).list(jdbc, GuestOrderRow.class).stream().findFirst();
    }

    public void validateDeunaPayment(UUID orderId, String reference) {
        DbCall.of("fn_validate_deuna_payment").with("p_order_id", orderId).with("p_deuna_reference", reference).run(jdbc);
    }

    public void rejectDeunaReceipt(UUID orderId, boolean fake) {
        DbCall.of("fn_reject_deuna_receipt").with("p_order_id", orderId).with("p_fake", fake).run(jdbc);
    }

    public void openReceiptClaim(UUID orderId, String reference, String message) {
        DbCall.of("fn_open_receipt_claim").with("p_order_id", orderId).withOptional("p_reference", reference)
                .withOptional("p_message", message).run(jdbc);
    }

    public void openGuestReceiptClaim(String qrToken, String reference) {
        DbCall.of("fn_open_receipt_claim").with("p_qr_token", qrToken).withOptional("p_reference", reference).run(jdbc);
    }

    public void resolveReceiptClaim(UUID claimId, ReceiptClaimStatus outcome, String answer, String reference) {
        DbCall.of("fn_resolve_receipt_claim").with("p_claim_id", claimId)
                .withEnum("p_outcome", "receipt_claim_status_enum", outcome).with("p_answer", answer)
                .withOptional("p_reference", reference).run(jdbc);
    }

    public void addOrderItem(UUID orderId, String itemJson) {
        DbCall.of("fn_add_order_item").with("p_order_id", orderId).withCast("p_item", "jsonb", itemJson).run(jdbc);
    }

    public void removeOrderItem(UUID orderItemId) {
        DbCall.of("fn_remove_order_item").with("p_order_item_id", orderItemId).run(jdbc);
    }

    /** Con el motivo que rige por defecto: lo pidió el cliente. */
    public void cancelOrder(UUID orderId) {
        DbCall.of("fn_cancel_order").with("p_order_id", orderId).run(jdbc);
    }

    public void acceptLegalDocument(UUID userId, String code) {
        DbCall.of("fn_accept_legal_document").with("p_user_id", userId).with("p_code", code).run(jdbc);
    }
}
