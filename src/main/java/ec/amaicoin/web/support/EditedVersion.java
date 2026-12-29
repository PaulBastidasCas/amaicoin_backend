package ec.amaicoin.web.support;

import ec.amaicoin.web.error.ApiException;
import org.springframework.http.HttpStatus;

/** Que un administrador no pise lo que otro guardó mientras él editaba (RNF-INT-09). */
public final class EditedVersion {

    private EditedVersion() {
    }

    /**
     * @param leida la que venía con los datos que se editaron; sin ella no se compara, y gana el último que guarda
     * @param que lo que se edita, como «este carrito»
     */
    public static void check(Long leida, long actual, String que) {
        if (leida != null && leida != actual) {
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT",
                    "Alguien cambió " + que + " mientras lo editabas: vuelve a cargarlo");
        }
    }
}
