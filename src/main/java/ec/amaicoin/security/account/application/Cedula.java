package ec.amaicoin.security.account.application;

import ec.amaicoin.web.error.ApiException;
import org.springframework.http.HttpStatus;

/** La cédula ecuatoriana (RN-19): 10 dígitos, provincia de 01 a 24 o 30, tercer dígito menor que 6 y módulo 10. */
public final class Cedula {

    private static final int EXTERIOR = 30;
    private static final int PROVINCIAS = 24;

    private Cedula() {
    }

    /** La base también la comprueba, pero sin decir qué dato está mal. */
    public static void check(String cedula) {
        if (!esValida(cedula)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CEDULA", "Esa cédula no es válida: revisa los 10 dígitos");
        }
    }

    private static boolean esValida(String cedula) {
        if (!cedula.matches("[0-9]{10}")) {
            return false;
        }
        int provincia = Integer.parseInt(cedula.substring(0, 2));
        if ((provincia < 1 || provincia > PROVINCIAS) && provincia != EXTERIOR || digito(cedula, 2) >= 6) {
            return false;
        }
        int suma = 0;
        for (int i = 0; i < 9; i++) {
            int valor = digito(cedula, i) * (i % 2 == 0 ? 2 : 1);
            suma += valor > 9 ? valor - 9 : valor;
        }
        return (10 - suma % 10) % 10 == digito(cedula, 9);
    }

    private static int digito(String cedula, int posicion) {
        return cedula.charAt(posicion) - '0';
    }
}
