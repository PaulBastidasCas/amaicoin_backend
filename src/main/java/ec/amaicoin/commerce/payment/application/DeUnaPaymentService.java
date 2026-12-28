package ec.amaicoin.commerce.payment.application;

import ec.amaicoin.domain.enums.PaymentMethod;
import ec.amaicoin.files.FileStorage;
import ec.amaicoin.files.ImageFile;
import ec.amaicoin.web.error.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Por transferencia se guarda la captura, con la huella que impide usarla dos veces. La revisa una persona. */
@Service
public class DeUnaPaymentService implements PaymentStrategy {

    private static final Logger log = LoggerFactory.getLogger(DeUnaPaymentService.class);

    private final FileStorage archivos;

    public DeUnaPaymentService(FileStorage archivos) {
        this.archivos = archivos;
    }

    @Override
    public PaymentMethod method() {
        return PaymentMethod.DEUNA;
    }

    @Override
    public PreparedPayment prepare(ImageFile captura) {
        if (captura == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "RECEIPT_REQUIRED",
                    "Para pagar con DeUna adjunta la captura de la transferencia");
        }
        return new PreparedPayment(archivos.saveReceipt(captura), captura.sha256());
    }

    /** La captura muestra datos bancarios: si ningún pedido la usa, no se queda guardada. */
    @Override
    public void discard(PreparedPayment pago) {
        if (!archivos.deleteReceipt(pago.receiptUrl())) {
            log.error("Quedó una captura sin pedido; bórrala a mano: {}", pago.receiptUrl());
        }
    }
}
