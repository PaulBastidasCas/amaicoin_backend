package ec.amaicoin.web.support;

import ec.amaicoin.web.error.ApiException;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;

/**
 * Lo que ven los demás estudiantes: el alias o, sin él, el nombre abreviado (RF-AUT-01.5 y RF-PRI-01.6). No lleva enlaces
 * ni teléfonos, ni se hace pasar por la tienda.
 */
public final class PublicName {

    /** El de una cuenta de Google cuyo nombre no tiene ninguna letra. */
    public static final String SIN_NOMBRE = "Usuario";

    /** Solo letras latinas: con una rusa, «Аdmin» parecería «Admin». Un punto, solo antes de un espacio o al final. */
    private static final Pattern ALIAS = Pattern.compile("(?!.*\\.\\S)[\\p{IsLatin}0-9'’. _-]+");

    /** Un año cabe; un teléfono, no. */
    private static final Pattern MUCHOS_NUMEROS = Pattern.compile("(?:[0-9][^0-9]*){5}");

    /** Así no puede empezar ninguna palabra. */
    private static final List<String> RESERVADAS = List.of("admin", "superadmin", "soporte", "moderador");
    private static final String MARCA = "amaicoin";
    private static final int LARGO = 120;

    private PublicName() {
    }

    /** @return el alias como se guarda, o {@code null} si está vacío: así se quita */
    public static String alias(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        String alias = Normalizer.normalize(texto, Normalizer.Form.NFC).strip();
        if (!ALIAS.matcher(alias).matches() || MUCHOS_NUMEROS.matcher(alias).find()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ALIAS",
                    "Tu alias puede tener letras, espacios, guiones y hasta 4 números, sin enlaces ni teléfonos");
        }
        rechazarReservadas(alias, "INVALID_ALIAS", "Ese alias parece de la tienda: elige otro");
        return alias;
    }

    /** Qué letras acepta un nombre lo dice {@link PersonName}. */
    public static void checkFullName(String nombre) {
        rechazarReservadas(nombre, "INVALID_NAME", "Escribe tu nombre: ese parece de la tienda");
    }

    /**
     * El nombre de una cuenta de Google, que nadie revisó, sin lo que {@link PersonName} no acepta. No se rechaza, porque
     * dejaría a alguien sin poder entrar: si aun así es ofensivo o falso, lo corrige el administrador.
     */
    public static String fromGoogle(String nombre) {
        String limpio = nombre == null ? "" : Normalizer.normalize(nombre, Normalizer.Form.NFC)
                .replaceAll("[^\\p{L}\\p{M}'’. -]+", " ")
                .replaceAll("\\.(?=\\S)", ". ")
                .replaceAll("\\s+", " ").strip();
        if (limpio.length() > LARGO) {
            limpio = limpio.substring(0, LARGO).strip();
        }
        return limpio.codePoints().anyMatch(Character::isLetter) ? limpio : SIN_NOMBRE;
    }

    private static void rechazarReservadas(String texto, String codigo, String mensaje) {
        // «Ádm1n» se compara como «admin».
        String simple = Normalizer.normalize(texto, Normalizer.Form.NFKD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replace('0', 'o').replace('1', 'i').replace('3', 'e').replace('4', 'a').replace('5', 's');
        boolean reservada = simple.replaceAll("[^a-z]", "").contains(MARCA);
        for (String palabra : simple.split("[^a-z]+")) {
            reservada |= RESERVADAS.stream().anyMatch(palabra::startsWith);
        }
        if (reservada) {
            throw new ApiException(HttpStatus.BAD_REQUEST, codigo, mensaje);
        }
    }
}
