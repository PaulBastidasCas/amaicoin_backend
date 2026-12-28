package ec.amaicoin.security.pin.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** De 4 a 6 dígitos. */
public record PinRequest(@NotNull @Pattern(regexp = PinRequest.FORMATO, message = PinRequest.MENSAJE) String pin) {

    static final String FORMATO = "[0-9]{4,6}";
    static final String MENSAJE = "debe tener de 4 a 6 dígitos";

    /** Spring escribe los datos recibidos en el registro de depuración. */
    @Override
    public String toString() {
        return "PinRequest[***]";
    }
}
