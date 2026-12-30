package ec.amaicoin.db.api.commerce;

import ec.amaicoin.db.api.DbCall;
import ec.amaicoin.domain.enums.CancelReason;
import ec.amaicoin.domain.enums.InventoryReason;
import ec.amaicoin.domain.enums.PaymentMethod;
import ec.amaicoin.domain.enums.ReceiptClaimStatus;
import ec.amaicoin.domain.enums.RefundMethod;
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

/** Las funciones de la base que usa el comercio: catálogo, pedidos, pagos, entregas, cajas e inventario. */
@Component
public class CommerceDb {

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

    public CommerceDb(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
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

    /** Los pedidos del panel del vendedor que coinciden con ese código. */
    public List<UUID> vendorFindOrders(String code) {
        return DbCall.of("fn_vendor_find_orders").with("p_code", code)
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

    public OrderTicketRow registerRefund(UUID orderId, RefundMethod method, String reference) {
        return DbCall.of("fn_register_refund").with("p_order_id", orderId).with("p_reference", reference)
                .withEnum("p_method", "refund_method_enum", method).list(jdbc, OrderTicketRow.class).getFirst();
    }

    /** El dinero de un pedido anulado sin validar nunca llegó. */
    public OrderTicketRow markPaymentMissing(UUID orderId, String note, boolean fake) {
        return DbCall.of("fn_mark_payment_missing").with("p_order_id", orderId).with("p_note", note)
                .with("p_fake", fake).list(jdbc, OrderTicketRow.class).getFirst();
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
}
