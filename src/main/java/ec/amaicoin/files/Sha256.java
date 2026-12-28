package ec.amaicoin.files;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** La huella SHA-256 de un archivo: cambia si cambia un solo byte. Es la misma que calcula {@code sha256sum}. */
public final class Sha256 {

    private Sha256() {
    }

    public static String of(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Esta JVM no tiene SHA-256", ex);
        }
    }
}
