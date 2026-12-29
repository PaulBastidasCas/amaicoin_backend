package ec.amaicoin.commerce.payment.application;

/** Lo que hay que guardar con el pedido según cómo se paga. Solo DeUna lleva una captura. */
public record PreparedPayment(String receiptUrl, String receiptSha256) {

    public static final PreparedPayment SIN_CAPTURA = new PreparedPayment(null, null);
}
