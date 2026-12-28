package ec.amaicoin.files;

import ec.amaicoin.web.error.ApiException;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;

/**
 * Una imagen recibida. El tipo se reconoce por su contenido, no por el nombre ni por lo que diga el navegador. No se
 * acepta SVG, que puede llevar programas.
 */
public record ImageFile(byte[] bytes, MediaType type) {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] RIFF = {'R', 'I', 'F', 'F'};
    private static final byte[] WEBP = {'W', 'E', 'B', 'P'};
    private static final int INICIO_WEBP = 8;

    public static ImageFile of(MultipartFile archivo) {
        try {
            return of(archivo.getBytes());
        } catch (IOException ex) {
            throw invalida();
        }
    }

    static ImageFile of(byte[] bytes) {
        if (contiene(bytes, 0, PNG)) {
            return new ImageFile(bytes, MediaType.IMAGE_PNG);
        }
        if (contiene(bytes, 0, JPEG)) {
            return new ImageFile(bytes, MediaType.IMAGE_JPEG);
        }
        if (contiene(bytes, 0, RIFF) && contiene(bytes, INICIO_WEBP, WEBP)) {
            return new ImageFile(bytes, MediaType.valueOf("image/webp"));
        }
        throw invalida();
    }

    /** La huella que impide usar la misma captura en dos pedidos. */
    public String sha256() {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Esta JVM no tiene SHA-256", ex);
        }
    }

    private static boolean contiene(byte[] bytes, int desde, byte[] firma) {
        if (bytes.length < desde + firma.length) {
            return false;
        }
        for (int i = 0; i < firma.length; i++) {
            if (bytes[desde + i] != firma[i]) {
                return false;
            }
        }
        return true;
    }

    private static ApiException invalida() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IMAGE", "Sube una imagen JPG, PNG o WebP");
    }
}
