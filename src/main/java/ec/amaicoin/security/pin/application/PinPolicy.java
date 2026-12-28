package ec.amaicoin.security.pin.application;

import ec.amaicoin.web.error.ApiException;
import org.springframework.http.HttpStatus;

/** Qué PIN se aceptan. Con tres intentos antes del bloqueo, lo que hay que evitar son los que cualquiera probaría. */
final class PinPolicy {

    private PinPolicy() {
    }

    static void check(String pin) {
        int paso = pin.charAt(1) - pin.charAt(0);
        if (Math.abs(paso) <= 1 && siempreIgual(pin, paso)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "WEAK_PIN",
                    "Ese PIN es muy fácil: no uses dígitos iguales ni seguidos, como 1111 o 1234");
        }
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
