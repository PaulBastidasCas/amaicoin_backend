package ec.amaicoin.files;

import java.net.URI;
import java.time.Duration;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Hace de Cloudinary en desarrollo y en las pruebas, también las de carga: guarda en la memoria las últimas {@value #MAXIMO}. El
 * enlace lleva la imagen adentro.
 */
public class LocalStorage implements FileStorage {

    private static final int MAXIMO = 500;

    private final Map<String, ImageFile> imagenes = Collections.synchronizedMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, ImageFile> masAntigua) {
            return size() > MAXIMO;
        }
    });

    @Override
    public String saveReceipt(ImageFile imagen) {
        return guardar("comprobantes", imagen);
    }

    @Override
    public URI receiptLink(String direccion, Duration vigencia) {
        ImageFile imagen = imagenes.get(direccion);
        return imagen == null ? URI.create(direccion)
                : URI.create("data:" + imagen.type() + ";base64," + Base64.getEncoder().encodeToString(imagen.bytes()));
    }

    @Override
    public boolean deleteReceipt(String direccion) {
        imagenes.remove(direccion);
        return true;
    }

    @Override
    public String saveProductImage(ImageFile imagen) {
        return guardar("productos", imagen);
    }

    /** Cuántas imágenes hay guardadas. */
    public int count() {
        return imagenes.size();
    }

    private String guardar(String carpeta, ImageFile imagen) {
        String direccion = "https://archivos.invalid/" + carpeta + "/" + UUID.randomUUID();
        imagenes.put(direccion, imagen);
        return direccion;
    }
}
