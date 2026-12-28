package ec.amaicoin.commerce.payment.application;

import ec.amaicoin.domain.enums.PaymentMethod;
import ec.amaicoin.files.ImageFile;

/** Lo que cada forma de pago necesita antes de crear el pedido. Se llama fuera de la transacción. */
public interface PaymentStrategy {

    PaymentMethod method();

    /** @param captura la que envió el cliente, o {@code null} */
    PreparedPayment prepare(ImageFile captura);

    /** El pedido no usó lo que se preparó. */
    default void discard(PreparedPayment pago) {
        // Solo DeUna guarda algo antes de crear el pedido.
    }
}
