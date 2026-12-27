package ec.amaicoin.security.auth.application;

import ec.amaicoin.db.api.DbApi;
import ec.amaicoin.domain.enums.AuthTokenPurpose;
import ec.amaicoin.security.auth.infrastructure.PasswordHasher;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.ClientInfo;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El registro con correo y los enlaces de un solo uso (RF-AUT-03). La contraseña la define quien abre el enlace, no quien
 * escribió el correo. Pedir un enlace responde lo mismo exista o no la cuenta.
 */
@Service
public class RegistrationService {

    private final DbApi db;
    private final LinkMailer correos;
    private final PasswordPolicy politica;
    private final PasswordHasher hasher;
    private final TransactionTemplate transaccion;

    public RegistrationService(DbApi db, LinkMailer correos, PasswordPolicy politica, PasswordHasher hasher,
            TransactionTemplate transaccion) {
        this.db = db;
        this.correos = correos;
        this.politica = politica;
        this.hasher = hasher;
        this.transaccion = transaccion;
    }

    @Transactional
    public void register(String email, String fullName, ClientInfo cliente) {
        db.authRegisterLocal(email, fullName, cliente.ip())
                .ifPresent(enlace -> correos.send(AuthTokenPurpose.EMAIL_VERIFY, enlace));
    }

    @Transactional
    public void requestLink(String email, AuthTokenPurpose proposito, ClientInfo cliente) {
        if (proposito == AuthTokenPurpose.PIN_RESET) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "El PIN se recupera desde tu cuenta");
        }
        db.authRequestLink(email, proposito, cliente.ip()).ifPresent(enlace -> correos.send(proposito, enlace));
    }

    public void verifyEmail(String token, String clave) {
        String hash = aceptar(clave);
        transaccion.executeWithoutResult(estado -> db.authVerifyEmail(token, hash));
    }

    public void resetPassword(String token, String clave) {
        String hash = aceptar(clave);
        transaccion.executeWithoutResult(estado -> db.authResetPassword(token, hash));
    }

    @Transactional
    public void unlock(String token) {
        db.authUnlockAccount(token);
    }

    /** Antes de usar el enlace: si la contraseña no sirve, el usuario puede elegir otra sin pedir un enlace nuevo. */
    private String aceptar(String clave) {
        politica.check(clave);
        return hasher.hash(clave);
    }
}
