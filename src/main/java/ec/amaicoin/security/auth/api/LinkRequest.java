package ec.amaicoin.security.auth.api;

import ec.amaicoin.domain.enums.AuthTokenPurpose;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Qué enlace se necesita y a qué correo. */
public record LinkRequest(@NotBlank @Email @Size(max = 255) String email, @NotNull AuthTokenPurpose purpose) {
}
