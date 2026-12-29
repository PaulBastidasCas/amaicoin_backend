package ec.amaicoin.security.auth.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** El ID token que Google le entrega a la PWA. */
public record GoogleLoginRequest(@NotBlank @Size(max = 4096) String idToken) {

    /** Spring escribe los datos recibidos en el registro de depuración. */
    @Override
    public String toString() {
        return "GoogleLoginRequest[***]";
    }
}
