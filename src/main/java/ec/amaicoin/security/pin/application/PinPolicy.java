package ec.amaicoin.security.pin.application;

import ec.amaicoin.web.error.ApiException;
import org.springframework.http.HttpStatus;

/** Qué PIN se aceptan. Con tres intentos antes del bloqueo, lo que hay que evitar son los que cualquiera probaría. */
final class PinPolicy {

    private static final int DE_ADMINISTRADOR = 6;

    private PinPolicy() {
    }

    static void check(String pin) {
        int paso = pin.charAt(1) - pin.charAt(0);
        if (Math.abs(paso) <= 1 && siempreIgual(pin, paso)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "WEAK_PIN",
                    "Ese PIN es muy fácil: no uses dígitos iguales ni seguidos, como 1111 o 1234");
        }
    }

    /** Protege la cuenta que recibe los pagos y los permisos: con 6 dígitos, tres intentos aciertan 3 de cada millón. */
    static void checkAdmin(String pin) {
        if (pin.length() != DE_ADMINISTRADOR) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "WEAK_PIN", "El PIN de un administrador lleva 6 dígitos");
        }
        check(pin);
    }

    private static boolean siempreIgual(String pin, int paso) {
        for (int i = 1; i < pin.length(); i++) {
            if (pin.charAt(i) - pin.charAt(i - 1) != paso) {
                return false;
            }
        }
        return true;
    }
}
