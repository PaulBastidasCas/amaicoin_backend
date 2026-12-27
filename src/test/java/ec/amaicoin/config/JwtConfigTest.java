package ec.amaicoin.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Base64;
import org.junit.jupiter.api.Test;

/** Las claves del JWT llegan por variables de entorno, con o sin saltos de línea. */
class JwtConfigTest {

    private final JwtConfig config = new JwtConfig();

    @Test
    void leeLasClavesEnPem() throws Exception {
        KeyPair claves = nuevas();
        String privada = "-----BEGIN PRIVATE KEY-----\n" + base64(claves.getPrivate().getEncoded(), "\n")
                + "\n-----END PRIVATE KEY-----\n";
        String publica = "-----BEGIN PUBLIC KEY-----\\n" + base64(claves.getPublic().getEncoded(), "\\n")
                + "\\n-----END PUBLIC KEY-----";
        KeyPair leidas = config.jwtKeys(propiedades(privada, publica, false));
        assertThat(leidas.getPrivate()).isEqualTo(claves.getPrivate());
        assertThat(leidas.getPublic()).isEqualTo(claves.getPublic());
    }

    @Test
    void sinClavesValidasNoArranca() throws Exception {
        String privada = base64(nuevas().getPrivate().getEncoded(), "\n");
        String deOtroPar = base64(nuevas().getPublic().getEncoded(), "\n");
        assertThatThrownBy(() -> config.jwtKeys(propiedades("", "", false))).hasMessageContaining("Faltan");
        assertThatThrownBy(() -> config.jwtKeys(propiedades(privada, deOtroPar, false))).hasMessageContaining("no son un par");
        assertThatThrownBy(() -> config.jwtKeys(propiedades("clave-secreta", deOtroPar, false)))
                .hasMessageNotContaining("clave-secreta");
        assertThat(config.jwtKeys(propiedades("", "", true))).isNotNull();
    }

    private static JwtProperties propiedades(String privada, String publica, boolean crear) {
        return new JwtProperties(privada, publica, Duration.ofMinutes(15), crear);
    }

    private static KeyPair nuevas() throws NoSuchAlgorithmException {
        KeyPairGenerator generador = KeyPairGenerator.getInstance("RSA");
        generador.initialize(2048);
        return generador.generateKeyPair();
    }

    private static String base64(byte[] clave, String salto) {
        return Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(clave).replace("\n", salto);
    }
}
