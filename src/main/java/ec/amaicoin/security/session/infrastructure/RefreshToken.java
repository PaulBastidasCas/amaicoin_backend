package ec.amaicoin.security.session.infrastructure;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/** El valor que viaja en la cookie: 256 bits al azar. La base guarda solo su SHA-256. */
public final class RefreshToken {

    private static final int BYTES = 32;
    private static final SecureRandom AZAR = new SecureRandom();

    private RefreshToken() {
    }

    public static String create() {
        byte[] valor = new byte[BYTES];
        AZAR.nextBytes(valor);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(valor);
    }

    public static String hash(String token) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Esta JVM no tiene SHA-256", ex);
        }
    }
}
