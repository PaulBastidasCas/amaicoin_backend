package ec.amaicoin.security.auth.application;

import ec.amaicoin.db.api.CommonDb;
import ec.amaicoin.security.auth.infrastructure.LeakedPasswords;
import ec.amaicoin.web.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Qué contraseñas se aceptan (RF-AUT-03.3): largas y que no estén entre las filtradas. No se exigen símbolos. */
@Component
public class PasswordPolicy {

    private final CommonDb db;
    private final LeakedPasswords filtradas;

    public PasswordPolicy(CommonDb db, LeakedPasswords filtradas) {
        this.db = db;
        this.filtradas = filtradas;
    }

    @Transactional(readOnly = true)
    public void check(String clave) {
        int minimo = db.intSetting("password_min_length");
        if (clave.codePointCount(0, clave.length()) < minimo) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "WEAK_PASSWORD",
                    "La contraseña debe tener al menos " + minimo + " caracteres");
        }
        if (filtradas.contains(clave)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "WEAK_PASSWORD",
                    "Esa contraseña es muy conocida: elige otra");
        }
    }
}
