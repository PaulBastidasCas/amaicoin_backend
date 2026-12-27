package ec.amaicoin.security.auth.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** El token del enlace y la contraseña que eligió quien lo abrió. */
public record NewPasswordRequest(@NotBlank @Size(max = 100) String token, @NotBlank @Size(max = 128) String password) {

    /** Spring escribe los datos recibidos en el registro de depuración. */
    @Override
    public String toString() {
        return "NewPasswordRequest[***]";
    }
}
