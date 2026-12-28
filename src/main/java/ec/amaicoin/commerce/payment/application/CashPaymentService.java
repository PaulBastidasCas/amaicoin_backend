package ec.amaicoin.commerce.payment.application;

import ec.amaicoin.domain.enums.PaymentMethod;
import ec.amaicoin.files.ImageFile;
import org.springframework.stereotype.Service;

/** En efectivo se cobra al entregar: no hay nada que preparar. */
@Service
public class CashPaymentService implements PaymentStrategy {

    @Override
    public PaymentMethod method() {
        return PaymentMethod.CASH;
    }

    @Override
    public PreparedPayment prepare(ImageFile captura) {
        return PreparedPayment.SIN_CAPTURA;
    }
}
