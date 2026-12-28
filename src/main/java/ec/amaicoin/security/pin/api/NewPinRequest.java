package ec.amaicoin.security.pin.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** El token del enlace del correo y el PIN nuevo. */
public record NewPinRequest(@NotBlank @Size(max = 200) String token,
        @NotNull @Pattern(regexp = PinRequest.FORMATO, message = PinRequest.MENSAJE) String pin) {

    /** Spring escribe los datos recibidos en el registro de depuración. */
    @Override
    public String toString() {
        return "NewPinRequest[***]";
    }
}
