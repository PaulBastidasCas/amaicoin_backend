package ec.amaicoin.security.account.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** {@code password} puede faltar si ingresó con ella hace menos de 5 minutos; si hace falta, responde {@code AP018}. */
public record GoogleLinkRequest(@NotBlank @Size(max = 4096) String idToken, @Size(max = 128) String password) {

    /** Spring escribe los datos recibidos en el registro de depuración. */
    @Override
    public String toString() {
        return "GoogleLinkRequest[***]";
    }
}
