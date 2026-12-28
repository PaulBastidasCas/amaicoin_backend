package ec.amaicoin.commerce.payment.application;

import java.net.URI;

/** Un enlace para ver una captura. Pasados esos segundos, hay que pedir otro. */
public record ReceiptLink(URI url, long expiresInSeconds) {
}
