package ec.amaicoin.db.api;

import ec.amaicoin.domain.enums.AuthTokenPurpose;
import ec.amaicoin.domain.enums.CancelReason;
import ec.amaicoin.domain.enums.CoinReason;
import ec.amaicoin.domain.enums.GameDifficulty;
import ec.amaicoin.domain.enums.InventoryReason;
import ec.amaicoin.domain.enums.PaymentMethod;
import ec.amaicoin.domain.enums.RankingKind;
import ec.amaicoin.domain.enums.ReceiptClaimStatus;
import ec.amaicoin.domain.enums.RefundMethod;
import ec.amaicoin.domain.enums.UserRole;
import ec.amaicoin.domain.enums.WalletCurrency;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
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

    /** Un administrador al que se le avisa. {@code isActor}: es el que hizo el cambio; nadie, si avisa una tarea programada. */
    public record AlertRecipient(String email, String fullName, boolean isActor) {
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

    /** El mejor puntaje de la semana en un juego y su puesto. */
    public record GameWeek(int bestScore, int rankPosition) {
    }

    public record CreatedGuestOrder(String qrToken, GuestOrderRow order) {
    }

    /**
     * Una captura ya guardada. {@code late}: el apartado había vencido, y lo que queda es devolver el dinero.
     * {@code discardedUrl}: la que reemplazó y hay que borrar, o {@code null}.
     */
    public record SubmittedReceipt(UUID orderId, String receiptUrl, boolean late, String discardedUrl) {
    }

    /** Las capturas por validar. {@code urgent}: las que llevan rato y su turno ya empezó o está por empezar. */
    public record ReceiptsWaiting(int waiting, int oldestMinutes, int urgent) {
    }

    public record StoredReceipt(UUID orderId, String url) {
    }

    /** Una caja que sigue abierta aunque su turno terminó. */
    public record ForgottenCashSession(String cartName, String slotName, LocalDate serviceDate, String openedByName) {
    }

    private final JdbcTemplate jdbc;

    public DbApi(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** La hora de la base. Los plazos se miden con ella y no con la de cada servidor. */
    public OffsetDateTime now() {
        return jdbc.queryForObject("SELECT clock_timestamp()", OffsetDateTime.class);
    }

    /** La fecha de hoy en Ecuador. */
    public LocalDate today() {
        return jdbc.queryForObject("SELECT fn_local_today()", LocalDate.class);
    }

    /** El instante en que empieza ese día en Ecuador. */
    public OffsetDateTime midnight(LocalDate day) {
        return jdbc.queryForObject("SELECT fn_local_midnight(?)", OffsetDateTime.class, day);
    }

    /** Un parámetro entero de app_settings. */
    public int intSetting(String clave) {
        return jdbc.queryForObject("SELECT fn_setting_int(?)", Integer.class, clave);
    }

    /** Un parámetro de sí o no de app_settings. */
    public boolean boolSetting(String clave) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT fn_setting_bool(?)", Boolean.class, clave));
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

    /** Los administradores activos, para avisarles de un cambio delicado o de lo que espera por ellos. */
    public List<AlertRecipient> adminAlertRecipients() {
        return DbCall.of("fn_admin_alert_recipients").list(jdbc, (fila, n) -> new AlertRecipient(fila.getString("email"),
                fila.getString("full_name"), fila.getBoolean("is_actor")));       // sin actor llega vacío: es falso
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

    /** @param at instante que se consulta; sin él, ahora */
    public List<ActiveCatalogRow> activeCatalog(UUID locationId, OffsetDateTime at) {
        return DbCall.of("fn_get_active_catalog").with("p_location_id", locationId).withOptional("p_at", at)
                .list(jdbc, ActiveCatalogRow.class);
    }

    public List<DigitalCatalogRow> digitalCatalog() {
        return DbCall.of("fn_get_digital_catalog").list(jdbc, DigitalCatalogRow.class);
    }

    /**
     * Crea el pedido del actor y lo devuelve completo, una fila por línea. Con una clave repetida devuelve el que ya existe. Uno por
     * DeUna queda apartado unos minutos, hasta que llegue su captura con {@link #submitReceipt}.
     */
    public List<OrderDetailRow> createOrder(PaymentMethod method, String itemsJson, String requestKey, UUID scheduleId,
            LocalDate serviceDate) {
        return pedir(method, itemsJson, requestKey, scheduleId, serviceDate).andRead("fn_order_detail", "id")
                .list(jdbc, OrderDetailRow.class);
    }

    /** Igual que {@link #createOrder}, sin actor. */
    public CreatedGuestOrder createGuestOrder(PaymentMethod method, String itemsJson, String requestKey, UUID scheduleId,
            LocalDate serviceDate) {
        RowMapper<GuestOrderRow> pedido = DataClassRowMapper.newInstance(GuestOrderRow.class);
        return pedir(method, itemsJson, requestKey, scheduleId, serviceDate).andRead("fn_guest_order", "qr_token")
                .one(jdbc, (fila, n) -> new CreatedGuestOrder(fila.getString("read_by"), pedido.mapRow(fila, n)));
    }

    private static DbCall pedir(PaymentMethod method, String itemsJson, String requestKey, UUID scheduleId,
            LocalDate serviceDate) {
        return DbCall.of("fn_create_order")
                .withEnum("p_payment_method", "payment_method_enum", method)
                .withCast("p_items", "jsonb", itemsJson)
                .with("p_request_key", requestKey)
                .withOptional("p_schedule_id", scheduleId)
                .withOptional("p_service_date", serviceDate);
    }

    /** El pedido propio, una fila por línea. Vacío si no existe o es de otra persona. */
    public List<OrderDetailRow> orderDetail(UUID orderId) {
        return DbCall.of("fn_order_detail").with("p_order_id", orderId).list(jdbc, OrderDetailRow.class);
    }

    /**
     * ¿Hay que guardar esa captura? Es falso si ya está guardada, porque el cliente reintentó. Si ese pedido no la espera, lanza
     * el error. El estudiante lo identifica con {@code orderId}, y el invitado, con {@code qrToken}.
     */
    public boolean receiptExpected(String receiptSha256, UUID orderId, String qrToken) {
        return DbCall.of("fn_receipt_expected").with("p_receipt_sha256", receiptSha256)
                .withOptional("p_order_id", orderId).withOptional("p_qr_token", qrToken)
                .one(jdbc, (fila, n) -> fila.getBoolean(1));
    }

    /** @param reference el número de transacción que muestra DeUna */
    public SubmittedReceipt submitReceipt(String receiptUrl, String receiptSha256, String reference, UUID orderId,
            String qrToken) {
        return DbCall.of("fn_submit_deuna_receipt").withCast("p_receipt_image_url", "text", receiptUrl)
                .with("p_receipt_sha256", receiptSha256).with("p_reference", reference)
                .withOptional("p_order_id", orderId).withOptional("p_qr_token", qrToken)
                .one(jdbc, (fila, n) -> new SubmittedReceipt(fila.getObject("order_id", UUID.class),
                        fila.getString("receipt_image_url"), fila.getBoolean("is_late"), fila.getString("discarded_url")));
    }

    /** Esa captura reemplazada ya no existe en el almacenamiento. */
    public void forgetDiscardedReceipt(UUID orderId, String url) {
        DbCall.of("fn_forget_discarded_receipt").with("p_order_id", orderId).with("p_url", url).run(jdbc);
    }

    /** Las reemplazadas que todavía no se confirmó que se borraran. */
    public List<StoredReceipt> discardedReceipts(int limit) {
        return DbCall.of("fn_admin_discarded_receipts").with("p_limit", limit).list(jdbc, (fila, n) ->
                new StoredReceipt(fila.getObject("order_id", UUID.class), fila.getString("url")));
    }

    public ReceiptsWaiting receiptsWaiting() {
        return DbCall.of("fn_receipts_waiting").list(jdbc, ReceiptsWaiting.class).getFirst();
    }

    /** El pedido de un invitado, por el secreto de su QR. */
    public Optional<GuestOrderRow> guestOrder(String qrToken) {
        return DbCall.of("fn_guest_order").with("p_qr_token", qrToken).list(jdbc, GuestOrderRow.class).stream().findFirst();
    }

    /** @param confirmed si el administrador ya vio el aviso de que el número no es el de ese cliente (AP021) */
    public void validateDeunaPayment(UUID orderId, String reference, boolean confirmed) {
        DbCall.of("fn_validate_deuna_payment").with("p_order_id", orderId).with("p_deuna_reference", reference)
                .with("p_confirmed", confirmed).run(jdbc);
    }

    /** @param reference el número de su propio pago; sin él, el pedido deja de estar validado */
    public OrderTicketRow fixValidation(UUID orderId, String note, String reference) {
        return DbCall.of("fn_admin_fix_validation").with("p_order_id", orderId).with("p_note", note)
                .withOptional("p_reference", reference).list(jdbc, OrderTicketRow.class).getFirst();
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

    /** Devuelve el pedido como quedó, igual que las dos siguientes. */
    public List<OrderDetailRow> addOrderItem(UUID orderId, String itemJson) {
        return DbCall.of("fn_add_order_item").with("p_order_id", orderId).withCast("p_item", "jsonb", itemJson)
                .andRead("fn_order_detail", "order_id").list(jdbc, OrderDetailRow.class);
    }

    public List<OrderDetailRow> removeOrderItem(UUID orderItemId) {
        return DbCall.of("fn_remove_order_item").with("p_order_item_id", orderItemId)
                .andRead("fn_order_detail", "order_id").list(jdbc, OrderDetailRow.class);
    }

    /** Con el motivo que rige por defecto: lo pidió el cliente. */
    public List<OrderDetailRow> cancelOrder(UUID orderId) {
        return DbCall.of("fn_cancel_order").with("p_order_id", orderId)
                .andRead("fn_order_detail", "order_id").list(jdbc, OrderDetailRow.class);
    }

    public OrderTicketRow cancelOrder(UUID orderId, CancelReason reason) {
        return DbCall.of("fn_cancel_order").with("p_order_id", orderId)
                .withEnum("p_reason", "cancel_reason_enum", reason).list(jdbc, OrderTicketRow.class).getFirst();
    }

    /** Los pedidos del panel del vendedor que coinciden con un código o una cédula. */
    public List<UUID> vendorFindOrders(String code, String cedula) {
        return DbCall.of("fn_vendor_find_orders").withOptional("p_code", code).withOptional("p_cedula", cedula)
                .list(jdbc, (fila, n) -> fila.getObject("order_id", UUID.class));
    }

    public OrderTicketRow dispatchOrder(UUID orderId, String code, UUID cartId) {
        return DbCall.of("fn_dispatch_order").with("p_order_id", orderId).withOptional("p_code", code)
                .withOptional("p_cart_id", cartId).list(jdbc, OrderTicketRow.class).getFirst();
    }

    public OrderTicketRow extendPickup(UUID orderId, LocalDate day, String note) {
        return DbCall.of("fn_admin_extend_pickup").with("p_order_id", orderId).with("p_day", day)
                .with("p_note", note).list(jdbc, OrderTicketRow.class).getFirst();
    }

    public UUID openCashSession(UUID scheduleId, BigDecimal openingAmount) {
        return DbCall.of("fn_open_cash_session").with("p_schedule_id", scheduleId)
                .with("p_opening_amount", openingAmount).one(jdbc, (fila, n) -> fila.getObject("id", UUID.class));
    }

    /** @param countsJson las unidades que hay de cada producto que dio {@link #productsToCount} */
    public void closeCashSession(UUID sessionId, BigDecimal counted, String countsJson, String note) {
        DbCall.of("fn_close_cash_session").with("p_session_id", sessionId).with("p_counted_amount", counted)
                .withCast("p_counts", "jsonb", countsJson).withOptional("p_note", note).run(jdbc);
    }

    public List<ProductToCountRow> productsToCount(UUID sessionId) {
        return DbCall.of("fn_stock_to_count").with("p_session_id", sessionId).list(jdbc, ProductToCountRow.class);
    }

    public void registerDirectSale(UUID sessionId, String itemsJson, String requestKey) {
        DbCall.of("fn_register_direct_sale").with("p_session_id", sessionId).withCast("p_items", "jsonb", itemsJson)
                .with("p_request_key", requestKey).run(jdbc);
    }

    public void voidDirectSale(UUID saleId, String note) {
        DbCall.of("fn_void_direct_sale").with("p_sale_id", saleId).with("p_note", note).run(jdbc);
    }

    /** Aplica un movimiento de inventario y devuelve cuánto queda. */
    public int adjustInventory(UUID cartId, UUID productId, int delta, InventoryReason reason, String note,
            String requestKey) {
        return DbCall.of("fn_inventory_adjust").with("p_cart_id", cartId).with("p_product_id", productId)
                .with("p_delta", delta).withEnum("p_reason", "inventory_reason_enum", reason).with("p_note", note)
                .with("p_request_key", requestKey).one(jdbc, (fila, n) -> fila.getInt(1));
    }

    /** Vence los pedidos fuera de plazo y las partidas sin terminar. */
    public void closeFinishedShifts() {
        jdbc.execute("CALL sp_close_finished_shifts()");
    }

    /** Las cajas que siguen abiertas una hora después de su turno. */
    public List<ForgottenCashSession> forgottenCashSessions() {
        return DbCall.of("fn_admin_forgotten_cash_sessions").list(jdbc, ForgottenCashSession.class);
    }

    /** Suelta los pedidos por DeUna que se apartaron y cuya captura no llegó a tiempo. */
    public void expireReceiptHolds() {
        jdbc.execute("CALL sp_expire_receipt_holds()");
    }

    /** Borra hasta {@code limit} filas de cada tabla. Si devuelve {@code limit}, quedan más. */
    public int purgeSecurityData(int limit) {
        return DbCall.of("fn_purge_security_data").with("p_limit", limit).one(jdbc, (fila, n) -> fila.getInt(1));
    }

    /** Borra los datos de hasta {@code limit} cuentas que nadie confirmó, y dice de cuántas. */
    public int purgeUnverifiedAccounts(int limit) {
        return DbCall.of("fn_purge_unverified_accounts").with("p_limit", limit).one(jdbc, (fila, n) -> fila.getInt(1));
    }

    public OrderTicketRow registerRefund(UUID orderId, RefundMethod method, String reference) {
        return DbCall.of("fn_register_refund").with("p_order_id", orderId).with("p_reference", reference)
                .withEnum("p_method", "refund_method_enum", method).list(jdbc, OrderTicketRow.class).getFirst();
    }

    /** El dinero de un pedido anulado sin validar nunca llegó. */
    public OrderTicketRow markPaymentMissing(UUID orderId, String note, boolean fake) {
        return DbCall.of("fn_mark_payment_missing").with("p_order_id", orderId).with("p_note", note)
                .with("p_fake", fake).list(jdbc, OrderTicketRow.class).getFirst();
    }

    /** Regala o corrige TiendaCoin. Es falso si esa solicitud ya se había aplicado. */
    public boolean adjustCoins(UUID userId, BigDecimal amount, String note, CoinReason reason, String requestKey) {
        return DbCall.of("fn_coin_admin_adjust").with("p_user_id", userId).with("p_amount", amount)
                .with("p_note", note).withEnum("p_reason", "coin_reason_enum", reason).with("p_request_key", requestKey)
                .one(jdbc, (fila, n) -> fila.getBoolean(1));
    }

    /** Las promociones vigentes, con los cupos que le quedan al actor. */
    public List<PromotionRow> promotions() {
        return DbCall.of("fn_get_promotions").list(jdbc, PromotionRow.class);
    }

    /** Publica la versión siguiente y devuelve su número. */
    public int publishLegalDocument(String code, String title, String url, String sha256) {
        return DbCall.of("fn_publish_legal_document").with("p_code", code).with("p_title", title).with("p_url", url)
                .with("p_sha256", sha256).one(jdbc, (fila, n) -> fila.getInt("version"));
    }

    /** Con 0 días levanta la pausa, y solo lo puede hacer un administrador. */
    public OffsetDateTime pauseGamification(UUID userId, int days) {
        return DbCall.of("fn_pause_gamification").with("p_user_id", userId).with("p_days", days)
                .one(jdbc, (fila, n) -> fila.getObject("gamification_paused_until", OffsetDateTime.class));
    }

    /** Los juegos encendidos y lo que le toca al actor en cada uno. */
    public List<GameRow> games() {
        return DbCall.of("fn_get_games").list(jdbc, GameRow.class);
    }

    /** Los niveles de todos los juegos encendidos, del más fácil al más difícil. */
    public List<GameLevelRow> gameLevels() {
        return DbCall.of("fn_get_game_levels").list(jdbc, GameLevelRow.class);
    }

    /** Vacío si el actor todavía no puntúa esta semana en ese juego. */
    public Optional<GameWeek> myGameWeek(String gameCode) {
        return DbCall.of("fn_my_game_week").with("p_game_code", gameCode).list(jdbc, GameWeek.class).stream().findFirst();
    }

    /** ¿Todavía no puede jugar porque le falta retirar una compra pagada con dinero? */
    public boolean gamesNeedPurchase(UUID userId) {
        return DbCall.of("fn_games_need_purchase").with("p_user_id", userId).one(jdbc, (fila, n) -> fila.getBoolean(1));
    }

    public GameSessionRow startGame(UUID userId, String gameCode, GameDifficulty level) {
        return DbCall.of("fn_game_start").with("p_user_id", userId).with("p_game_code", gameCode)
                .withOptionalEnum("p_level", "game_level_enum", level).list(jdbc, GameSessionRow.class).getFirst();
    }

    /** @param detailsJson un objeto JSON, o {@code null} */
    public GameSessionRow finishGame(UUID sessionId, UUID userId, boolean won, int score, Integer heartsLeft,
            String detailsJson) {
        DbCall llamada = DbCall.of("fn_game_finish").with("p_session_id", sessionId).with("p_user_id", userId)
                .with("p_won", won).with("p_score", score).withOptional("p_hearts_left", heartsLeft);
        if (detailsJson != null) {
            llamada.withCast("p_details", "jsonb", detailsJson);
        }
        return llamada.list(jdbc, GameSessionRow.class).getFirst();
    }

    public GameSessionRow abandonGame(UUID sessionId, UUID userId) {
        return DbCall.of("fn_game_abandon").with("p_session_id", sessionId).with("p_user_id", userId)
                .list(jdbc, GameSessionRow.class).getFirst();
    }

    public void voidGameSession(UUID sessionId, String note) {
        DbCall.of("fn_admin_void_game_session").with("p_session_id", sessionId).with("p_note", note).run(jdbc);
    }

    public void resetGameProgress(UUID userId, String gameCode, String note) {
        DbCall.of("fn_admin_reset_game_progress").with("p_user_id", userId).with("p_game_code", gameCode)
                .with("p_note", note).run(jdbc);
    }

    /** Comprueba ya las reglas que la base deja para el final: así su error llega con su mensaje. */
    public void checkDeferredRules() {
        jdbc.execute("SET CONSTRAINTS ALL IMMEDIATE");
    }

    public SpinRow spinRoulette(UUID userId, boolean extraSpin) {
        return DbCall.of("fn_spin_roulette").with("p_user_id", userId).with("p_use_extra_spin", extraSpin)
                .list(jdbc, SpinRow.class).getFirst();
    }

    public RedeemedCodeRow redeemCode(UUID userId, String code) {
        return DbCall.of("fn_redeem_code").with("p_user_id", userId).with("p_code", code)
                .list(jdbc, RedeemedCodeRow.class).getFirst();
    }

    /** Va con un producto digital o con TiendaCoin, no con los dos. */
    public List<String> generateCodes(UUID productId, int count, int quantity, OffsetDateTime expiresAt,
            int maxRedemptions, String prefix, BigDecimal storeCoin) {
        return DbCall.of("fn_generate_physical_codes")
                .withCast("p_reward_product_id", "uuid", productId == null ? null : productId.toString())
                .with("p_count", count).with("p_reward_quantity", quantity).withOptional("p_expires_at", expiresAt)
                .with("p_max_redemptions", maxRedemptions).with("p_prefix", prefix)
                .withOptional("p_reward_store_coin", storeCoin).list(jdbc, (fila, n) -> fila.getString(1));
    }

    public List<CharacterRow> myCharacters() {
        return DbCall.of("fn_my_characters").list(jdbc, CharacterRow.class);
    }

    /** @param priceTc el precio que vio el estudiante: si cambió, no se le cobra */
    public CharacterChangeRow changeCharacter(UUID userId, UUID productId, BigDecimal priceTc) {
        return DbCall.of("fn_change_character").with("p_user_id", userId).with("p_product_id", productId)
                .with("p_price_tc", priceTc).list(jdbc, CharacterChangeRow.class).getFirst();
    }

    public void setReferrer(UUID userId, String referralCode) {
        DbCall.of("fn_set_referrer").with("p_user_id", userId).with("p_referral_code", referralCode).run(jdbc);
    }

    /** Vacío si no hay una temporada en curso. */
    public Optional<PassRow> myPass() {
        return DbCall.of("fn_get_pass").list(jdbc, PassRow.class).stream().findFirst();
    }

    public List<PassMissionRow> myPassMissions() {
        return DbCall.of("fn_get_pass_missions").list(jdbc, PassMissionRow.class);
    }

    public List<PassRewardRow> myPassRewards() {
        return DbCall.of("fn_get_pass_rewards").list(jdbc, PassRewardRow.class);
    }

    /** Un borrador copiado de la última temporada. Sin nombre, lo pone la base. */
    public UUID createPassSeason(String name) {
        return DbCall.of("fn_admin_create_pass_season").withOptional("p_name", name)
                .one(jdbc, (fila, n) -> fila.getObject("id", UUID.class));
    }

    /** Sin {@code startsOn} le quita la fecha; sin {@code endsOn} dura lo que diga el parámetro. */
    public void schedulePassSeason(UUID seasonId, LocalDate startsOn, LocalDate endsOn) {
        DbCall.of("fn_admin_schedule_pass_season").with("p_season_id", seasonId)
                .withCast("p_starts_on", "date", startsOn == null ? null : startsOn.toString())
                .withOptional("p_ends_on", endsOn).run(jdbc);
    }

    /** Es falso si ya lo tenía. */
    public boolean grantPass(UUID userId, String note) {
        return DbCall.of("fn_admin_grant_pass").with("p_user_id", userId).with("p_note", note)
                .one(jdbc, (fila, n) -> fila.getBoolean(1));
    }

    /** Programa la siguiente temporada del Pase si ya toca. */
    public void rollPassSeason() {
        jdbc.execute("CALL sp_roll_pass_season()");
    }

    /** Regala un producto. Es falso si esa solicitud ya se había aplicado. */
    public boolean grantReward(UUID userId, UUID productId, int quantity, String note, String requestKey) {
        return DbCall.of("fn_admin_grant_reward").with("p_user_id", userId).with("p_product_id", productId)
                .with("p_quantity", quantity).with("p_note", note).with("p_request_key", requestKey)
                .one(jdbc, (fila, n) -> fila.getBoolean(1));
    }

    public void extendReward(UUID rewardId, int days, String note) {
        DbCall.of("fn_admin_extend_reward").with("p_reward_id", rewardId).with("p_days", days).with("p_note", note)
                .run(jdbc);
    }

    /** @param gameCode solo con los corazones; con lo demás, {@code null} */
    public boolean adjustWallet(UUID userId, WalletCurrency currency, int delta, String note, String requestKey,
            String gameCode) {
        return DbCall.of("fn_admin_wallet_adjust").with("p_user_id", userId)
                .withEnum("p_currency", "wallet_currency_enum", currency).with("p_delta", delta).with("p_note", note)
                .with("p_request_key", requestKey).withOptional("p_game_code", gameCode)
                .one(jdbc, (fila, n) -> fila.getBoolean(1));
    }

    public void expireRewards() {
        jdbc.execute("CALL sp_expire_rewards()");
    }

    public void expireInactiveCoins() {
        jdbc.execute("CALL sp_expire_inactive_coins()");
    }

    /** Cierra el último periodo y los anteriores que quedaron pendientes. Repetirlo no premia dos veces. */
    public void closeRanking(RankingKind kind) {
        jdbc.update("CALL sp_close_ranking(?::ranking_kind_enum)", kind.name());
    }

    /** Las capturas cuyo plazo venció, de la más antigua a la más nueva. */
    public List<StoredReceipt> receiptsToPurge(int limit) {
        return DbCall.of("fn_receipts_to_purge").with("p_limit", limit).list(jdbc, (fila, n) ->
                new StoredReceipt(fila.getObject("order_id", UUID.class), fila.getString("receipt_image_url")));
    }

    /** Confirma que esas capturas ya no existen. Queda solo su huella. */
    public void markReceiptsPurged(List<UUID> orderIds) {
        String ids = orderIds.stream().map(UUID::toString).collect(Collectors.joining(",", "{", "}"));
        DbCall.of("fn_mark_receipts_purged").withCast("p_order_ids", "uuid[]", ids).run(jdbc);
    }

    public void acceptLegalDocument(UUID userId, String code) {
        DbCall.of("fn_accept_legal_document").with("p_user_id", userId).with("p_code", code).run(jdbc);
    }
}
