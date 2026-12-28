package ec.amaicoin.files;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import ec.amaicoin.web.error.ApiException;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;

/** Las imágenes en Cloudinary. Las capturas usan la entrega autenticada: sin una firma, la dirección no abre nada. */
public class CloudinaryStorage implements FileStorage {

    private static final Logger log = LoggerFactory.getLogger(CloudinaryStorage.class);
    private static final String PRIVADA = "authenticated";
    private static final Pattern DIRECCION = Pattern.compile(
            "https://res\\.cloudinary\\.com/[^/]+/image/authenticated/v\\d+/(?<id>.+)\\.(?<formato>[a-z0-9]+)");

    private final Cloudinary cloudinary;
    private final Uploader uploader;

    public CloudinaryStorage(Cloudinary cloudinary) {
        this.cloudinary = cloudinary;
        this.uploader = cloudinary.uploader();          // uno solo: cada uno abre su propio cliente HTTP
    }

    @Override
    public String saveReceipt(ImageFile imagen) {
        Map<?, ?> guardada = subir(imagen, "comprobantes", PRIVADA);
        return "https://res.cloudinary.com/%s/image/%s/v%s/%s.%s".formatted(cloudinary.config.cloudName, PRIVADA,
                guardada.get("version"), guardada.get("public_id"), guardada.get("format"));
    }

    @Override
    public URI receiptLink(String direccion, Duration vigencia) {
        Matcher captura = leer(direccion);
        long vence = Instant.now().plus(vigencia).getEpochSecond();
        try {
            return URI.create(cloudinary.privateDownload(captura.group("id"), captura.group("formato"),
                    Map.of("type", PRIVADA, "expires_at", vence)));
        } catch (Exception ex) {                        // así lo declara la librería; solo calcula una firma
            throw new IllegalStateException("No se pudo firmar el enlace de una captura", ex);
        }
    }

    @Override
    public boolean deleteReceipt(String direccion) {
        try {
            Object resultado = uploader.destroy(leer(direccion).group("id"), Map.of("type", PRIVADA, "invalidate", true))
                    .get("result");
            return "ok".equals(resultado) || "not found".equals(resultado);
        } catch (IOException | RuntimeException ex) {
            log.warn("Cloudinary no confirmó el borrado de una captura: {}", ex.getMessage());
            return false;
        }
    }

    @Override
    public String saveProductImage(ImageFile imagen) {
        return subir(imagen, "productos", "upload").get("secure_url").toString();
    }

    private Map<?, ?> subir(ImageFile imagen, String carpeta, String entrega) {
        try {
            return uploader.upload(imagen.bytes(), Map.of("type", entrega, "resource_type", "image",
                    "public_id", carpeta + "/" + UUID.randomUUID()));
        } catch (IOException | RuntimeException ex) {
            log.error("Cloudinary no guardó una imagen: {}", ex.getMessage());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "FILES_UNAVAILABLE",
                    "No pudimos guardar la imagen: inténtalo en un momento");
        }
    }

    private static Matcher leer(String direccion) {
        Matcher partes = DIRECCION.matcher(direccion);
        if (!partes.matches()) {
            throw new IllegalArgumentException("Esa dirección no es de una captura guardada en Cloudinary");
        }
        return partes;
    }
}
