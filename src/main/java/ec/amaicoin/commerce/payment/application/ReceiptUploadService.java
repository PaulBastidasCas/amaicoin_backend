package ec.amaicoin.commerce.payment.application;

import ec.amaicoin.db.api.commerce.CommerceDb.SubmittedReceipt;
import ec.amaicoin.db.error.DbErrorCode;
import ec.amaicoin.files.FileStorage;
import ec.amaicoin.files.ImageFile;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * El segundo paso de pagar con DeUna: llega la captura de un pedido que ya estaba apartado. La imagen se guarda fuera de la
 * transacción, porque subirla puede tardar varios segundos y retendría una conexión. Una captura que alguien envió por un pago
 * nunca se pierde: si el apartado ya venció, el pedido queda en devoluciones por revisar. En los primeros minutos se puede cambiar
 * por otra, una sola vez (RF-PAG-01.21).
 */
@Service
public class ReceiptUploadService {

    private static final Logger log = LoggerFactory.getLogger(ReceiptUploadService.class);

    private final ReceiptService comprobantes;
    private final FileStorage archivos;

    public ReceiptUploadService(ReceiptService comprobantes, FileStorage archivos) {
        this.comprobantes = comprobantes;
        this.archivos = archivos;
    }

    /** La de un pedido del estudiante que llama. */
    public SubmittedReceipt send(UUID orderId, String reference, ImageFile captura) {
        return enviar(orderId, null, reference, captura);
    }

    /** La de un pedido sin cuenta, que se conoce por el secreto de su QR. */
    public SubmittedReceipt sendAsGuest(String qrToken, String reference, ImageFile captura) {
        return enviar(null, qrToken, reference, captura);
    }

    private SubmittedReceipt enviar(UUID orderId, String qrToken, String reference, ImageFile captura) {
        String huella = captura.sha256();
        if (!comprobantes.expected(huella, orderId, qrToken)) {
            return comprobantes.submit(null, huella, reference, orderId, qrToken);          // es un reintento: ya está guardada
        }
        String direccion = archivos.saveReceipt(captura);
        SubmittedReceipt guardada;
        try {
            guardada = comprobantes.submit(direccion, huella, reference, orderId, qrToken);
        } catch (RuntimeException ex) {
            if (noSeGuardo(ex)) {
                descartar(direccion);
            } else {
                log.warn("No se sabe si quedó guardada la captura {}", direccion);
            }
            throw ex;
        }
        if (!direccion.equals(guardada.receiptUrl())) {
            descartar(direccion);                       // dos envíos de la misma a la vez: quedó la otra
        } else if (guardada.discardedUrl() != null) {
            borrarAnterior(guardada);
        }
        return guardada;
    }

    /** La equivocada se borra enseguida. Si algo falla, la base la tiene anotada y ReceiptJobs lo intenta cada minuto. */
    private void borrarAnterior(SubmittedReceipt guardada) {
        try {
            if (archivos.deleteReceipt(guardada.discardedUrl())) {
                comprobantes.discarded(guardada.orderId(), guardada.discardedUrl());
            }
        } catch (RuntimeException ex) {                 // la nueva ya quedó: eso es lo que le importa al cliente
            log.warn("La captura que se cambió se borrará en el próximo minuto: {}", ex.getMessage());
        }
    }

    /** La captura muestra datos bancarios: si ningún pedido la usa, no se queda guardada. */
    private void descartar(String direccion) {
        if (!archivos.deleteReceipt(direccion)) {
            log.error("Quedó una captura sin pedido; bórrala a mano: {}", direccion);
        }
    }

    /** Si se cortó la conexión no se sabe si quedó: borrarla dejaría a un pedido sin su comprobante. */
    private static boolean noSeGuardo(RuntimeException error) {
        DbErrorCode codigo = DbErrorCode.of(error);
        return codigo != DbErrorCode.UNEXPECTED && codigo != DbErrorCode.UNAVAILABLE;
    }
}
