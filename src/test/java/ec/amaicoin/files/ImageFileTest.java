package ec.amaicoin.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.amaicoin.web.error.ApiException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ImageFileTest {

    @Test
    void elTipoSaleDelContenido() {
        assertThat(ImageFile.of(bytes("\u0089PNG\r\n\u001a\n...")).type()).hasToString("image/png");
        assertThat(ImageFile.of(bytes("\u00ff\u00d8\u00ff\u00e0...")).type()).hasToString("image/jpeg");
        assertThat(ImageFile.of(bytes("RIFF\u0001\u0002\u0003\u0004WEBPVP8 ")).type()).hasToString("image/webp");
    }

    @Test
    void loQueNoEsUnaFotoSeRechaza() {
        for (String contenido : new String[] {"", "RIFF", "RIFF....WAVE", "<svg onload='x()'/>", "%PDF-1.7", "GIF89a"}) {
            assertThatThrownBy(() -> ImageFile.of(bytes(contenido))).isInstanceOf(ApiException.class);
        }
    }

    @Test
    void laHuellaTieneLaFormaQuePideLaBase() {
        String huella = ImageFile.of(bytes("\u00ff\u00d8\u00ff")).sha256();
        assertThat(huella).matches("[0-9a-f]{64}").isNotEqualTo(ImageFile.of(bytes("\u00ff\u00d8\u00ff.")).sha256());
    }

    private static byte[] bytes(String texto) {
        return texto.getBytes(StandardCharsets.ISO_8859_1);
    }
}
