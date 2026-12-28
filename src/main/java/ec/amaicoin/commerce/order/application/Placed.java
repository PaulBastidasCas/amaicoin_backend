package ec.amaicoin.commerce.order.application;

/** Un pedido creado y la captura con la que quedó: si se repitió la solicitud, es la de la primera vez. */
public record Placed<T>(T order, String receiptUrl) {
}
