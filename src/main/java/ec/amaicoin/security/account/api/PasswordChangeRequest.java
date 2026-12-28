package ec.amaicoin.security.account.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordChangeRequest(@NotBlank @Size(max = 128) String currentPassword,
        @NotBlank @Size(max = 128) String newPassword) {

    /** Spring escribe los datos recibidos en el registro de depuración. */
    @Override
    public String toString() {
        return "PasswordChangeRequest[***]";
    }
}
