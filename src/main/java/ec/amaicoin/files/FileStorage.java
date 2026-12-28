package ec.amaicoin.files;

import java.net.URI;
import java.time.Duration;

/**
 * Las imágenes. Una captura de pago es privada: la dirección que se guarda no la abre, solo un enlace que vence. La
 * imagen de un producto es pública. Si el servicio no responde, lanza un error 503.
 */
public interface FileStorage {

    /** Guarda una captura y devuelve su dirección sin firma. */
    String saveReceipt(ImageFile imagen);

    /** Un enlace para ver una captura, que deja de servir al vencer. */
    URI receiptLink(String direccion, Duration vigencia);

    /** Borra una captura. Es verdadero solo si el servicio confirma que ya no está. */
    boolean deleteReceipt(String direccion);

    /** Guarda una imagen pública y devuelve su dirección. */
    String saveProductImage(ImageFile imagen);
}
