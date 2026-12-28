package ec.amaicoin.security.account.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** {@code cedula} se registra una sola vez: vacía, no cambia. Un {@code displayName} vacío quita el alias. */
public record ProfileData(@NotBlank @Size(max = 120) String fullName, @Size(max = 40) String displayName,
        @Size(max = 20) String cedula) {
}
