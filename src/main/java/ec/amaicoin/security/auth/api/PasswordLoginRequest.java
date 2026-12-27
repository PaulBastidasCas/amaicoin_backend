package ec.amaicoin.security.auth.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Correo y contraseña. */
public record PasswordLoginRequest(@NotBlank @Size(max = 255) String email, @NotBlank @Size(max = 128) String password) {

    /** Spring escribe los datos recibidos en el registro de depuración. */
    @Override
    public String toString() {
        return "PasswordLoginRequest[***]";
    }
}
