package ec.amaicoin.commerce.payment.application;

import ec.amaicoin.db.api.commerce.CommerceDb;
import ec.amaicoin.db.api.commerce.OrderTicketRow;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.commerce.CustomerOrder;
import ec.amaicoin.domain.enums.ReceiptClaimStatus;
import ec.amaicoin.domain.repository.commerce.AdminPendingVerificationsRepository;
import ec.amaicoin.domain.repository.commerce.AdminReceiptClaimsRepository;
import ec.amaicoin.domain.repository.commerce.CustomerOrderRepository;
import ec.amaicoin.domain.repository.commerce.UserRejectedReceiptsRepository;
import ec.amaicoin.files.FileStorage;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.PageResponse;
import java.time.Duration;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Los comprobantes de DeUna (RF-PAG-01 y RF-PAG-04): el administrador los valida, los rechaza y responde los reclamos.
 * Las consecuencias, como entregar lo digital o suspender la transferencia, las aplica la base.
 */
@Service
@DbRetry
@Transactional
public class ReceiptService {

    /** RF-PAG-01.12. */
    private static final Duration VIGENCIA_DEL_ENLACE = Duration.ofSeconds(60);

    private final CommerceDb db;
    private final FileStorage archivos;
    private final CustomerOrderRepository pedidos;
    private final AdminPendingVerificationsRepository pendientes;
    private final AdminReceiptClaimsRepository reclamos;
    private final UserRejectedReceiptsRepository rechazados;

    public ReceiptService(CommerceDb db, FileStorage archivos, CustomerOrderRepository pedidos,
            AdminPendingVerificationsRepository pendientes, AdminReceiptClaimsRepository reclamos,
            UserRejectedReceiptsRepository rechazados) {
        this.db = db;
        this.archivos = archivos;
        this.pedidos = pedidos;
        this.pendientes = pendientes;
        this.reclamos = reclamos;
        this.rechazados = rechazados;
    }

    /** ¿Hay que guardar esa captura? Es falso si ya está guardada. Si ese pedido no la espera, lanza el error. */
    public boolean expected(String receiptSha256, UUID orderId, String qrToken) {
        return db.receiptExpected(receiptSha256, orderId, qrToken);
    }

    /** Lo llama {@link ReceiptUploadService}, que antes guarda la imagen. */
    public CommerceDb.SubmittedReceipt submit(String receiptUrl, String receiptSha256, String reference, UUID orderId,
            String qrToken) {
        return db.submitReceipt(receiptUrl, receiptSha256, reference, orderId, qrToken);
    }

    /** La captura que se reemplazó ya se borró. */
    public void discarded(UUID orderId, String receiptUrl) {
        db.forgetDiscardedReceipt(orderId, receiptUrl);
    }

    /** Los que esperan validación, del más antiguo al más nuevo. */
    @Transactional(readOnly = true)
    public PageResponse<PendingReceipt> pending(Pageable pagina) {
        return PageResponse.of(pendientes.findAllByOrderByReceiptSentAt(pagina), PendingReceipt::of);
    }

    /** Cuántos esperan y cuántos urgen, para que el panel lo muestre sin pedir la lista. */
    @Transactional(readOnly = true)
    public CommerceDb.ReceiptsWaiting waiting() {
        return db.receiptsWaiting();
    }

    @Transactional(readOnly = true)
    public ReceiptLink link(UUID orderId) {
        String direccion = pedidos.findById(orderId).map(CustomerOrder::getReceiptImageUrl).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "RECEIPT_NOT_FOUND", "Ese pedido no tiene una captura guardada"));
        return new ReceiptLink(archivos.receiptLink(direccion, VIGENCIA_DEL_ENLACE), VIGENCIA_DEL_ENLACE.toSeconds());
    }

    /** @param confirmado si ya vio el aviso de que ese número no es el que escribió el cliente, o lo escribió otro */
    public void validate(UUID orderId, String referencia, boolean confirmado) {
        db.validateDeunaPayment(orderId, referencia, confirmado);
    }

    /**
     * Corrige una validación equivocada (RF-PAG-01.23).
     *
     * @param referencia el número de su propio pago; sin él, el pedido vuelve a la cola
     */
    public OrderTicketRow fixValidation(UUID orderId, String nota, String referencia) {
        return db.fixValidation(orderId, nota, referencia);
    }

    /** @param falso si cuenta como comprobante falso; una foto borrosa o equivocada, no */
    public void reject(UUID orderId, boolean falso) {
        db.rejectDeunaReceipt(orderId, falso);
    }

    /** Los abiertos, del más antiguo al más nuevo, o los ya respondidos, del último al primero. */
    @Transactional(readOnly = true)
    public PageResponse<ClaimSummary> claims(boolean abiertos, Pageable pagina) {
        return PageResponse.of(abiertos ? reclamos.findByStatusOrderByCreatedAt(ReceiptClaimStatus.OPEN, pagina)
                : reclamos.findByStatusNotOrderByResolvedAtDesc(ReceiptClaimStatus.OPEN, pagina), ClaimSummary::of);
    }

    public void resolve(UUID claimId, ReceiptClaimStatus resultado, String respuesta, String referencia) {
        db.resolveReceiptClaim(claimId, resultado, respuesta, referencia);
    }

    @Transactional(readOnly = true)
    public PageResponse<RejectedReceipt> rejected(UUID userId, Pageable pagina) {
        return PageResponse.of(rechazados.findByUserIdOrderByRejectedAtDesc(userId, pagina), RejectedReceipt::of);
    }

    /** Repetirlo mientras está abierto no crea otro. */
    public void claim(UUID orderId, String referencia, String mensaje) {
        db.openReceiptClaim(orderId, referencia, mensaje);
    }

    public void claimAsGuest(String qrToken, String referencia) {
        db.openGuestReceiptClaim(qrToken, referencia);
    }
}
