package ec.amaicoin.web.support;

/**
 * Cómo debe ser el nombre de una persona. Sale en los correos y, abreviado, en los rankings: no admite nada que parezca un
 * enlace.
 */
public final class PersonName {

    /** Letras de cualquier idioma, espacios, guiones y apóstrofos; un punto solo al final de una inicial. */
    public static final String PATTERN = "(?!.*\\.\\S)[\\p{L}\\p{M}'’. -]+";

    public static final String MESSAGE = "solo puede tener letras y espacios";

    private PersonName() {
    }
}
