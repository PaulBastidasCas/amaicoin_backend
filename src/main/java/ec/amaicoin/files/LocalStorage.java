package ec.amaicoin.files;

import java.net.URI;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Hace de Cloudinary en desarrollo y en las pruebas: guarda en la memoria. El enlace lleva la imagen adentro. */
public class LocalStorage implements FileStorage {

    private final Map<String, ImageFile> imagenes = new ConcurrentHashMap<>();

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
