package ec.amaicoin.security.auth.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** El token que venía en el enlace. */
public record TokenRequest(@NotBlank @Size(max = 100) String token) {

    /** Spring escribe los datos recibidos en el registro de depuración. */
    @Override
    public String toString() {
        return "TokenRequest[***]";
    }
}
