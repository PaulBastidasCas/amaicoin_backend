package ec.amaicoin.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cloudinary.Cloudinary;
import java.time.Duration;
import java.time.Instant;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** El enlace de una captura se firma aquí, sin llamar a Cloudinary. */
class CloudinaryStorageTest {

    private static final Duration MINUTO = Duration.ofSeconds(60);

    private final CloudinaryStorage archivos = new CloudinaryStorage(new Cloudinary("cloudinary://123:secreto@prueba"));

    @Test
    void elEnlaceVenceYNoLlevaLaClaveSecreta() {
        String enlace = archivos.receiptLink(
                "https://res.cloudinary.com/prueba/image/authenticated/v1700000000/comprobantes/abc.png", MINUTO).toString();
        assertThat(enlace).startsWith("https://api.cloudinary.com/v1_1/prueba/image/download?")
                .contains("type=authenticated", "format=png", "signature=").containsPattern("public_id=comprobantes(/|%2F)abc")
                .doesNotContain("secreto");
        Matcher vence = Pattern.compile("expires_at=(\\d+)").matcher(enlace);
        assertThat(vence.find()).isTrue();
        long segundos = Long.parseLong(vence.group(1)) - Instant.now().getEpochSecond();
        assertThat(segundos).isBetween(50L, 60L);
    }

    @Test
    void soloFirmaCapturas() {
        for (String ajena : new String[] {"https://otro.example/v1/comprobantes/abc.png",
                "https://res.cloudinary.com/prueba/image/upload/v1/productos/abc.png"}) {
            assertThatThrownBy(() -> archivos.receiptLink(ajena, MINUTO)).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
