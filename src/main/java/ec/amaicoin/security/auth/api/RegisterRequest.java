package ec.amaicoin.security.auth.api;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** El nombre sale en el correo de confirmación, así que no admite nada que parezca un enlace. */
public record RegisterRequest(@NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(min = 2, max = 120) @Pattern(regexp = NOMBRE, message = "solo puede tener letras y espacios")
        String fullName) {

    /** Letras de cualquier idioma, espacios, guiones y apóstrofos; un punto solo al final de una inicial. */
    static final String NOMBRE = "(?!.*\\.\\S)[\\p{L}\\p{M}'’. -]+";
}
