package ec.amaicoin.commerce.payment.application;

import ec.amaicoin.domain.enums.PaymentMethod;
import ec.amaicoin.files.ImageFile;
import org.springframework.stereotype.Service;

/** Con TiendaCoin, la base descuenta el saldo en la misma transacción que crea el pedido. */
@Service
public class StoreCoinPaymentService implements PaymentStrategy {

    @Override
    public PaymentMethod method() {
        return PaymentMethod.STORE_COIN;
    }

    @Override
    public PreparedPayment prepare(ImageFile captura) {
        return PreparedPayment.SIN_CAPTURA;
    }
}
