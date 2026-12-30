package ec.amaicoin.security.auth.application;

import ec.amaicoin.db.api.security.SecurityDb;
import ec.amaicoin.db.error.DbErrorCode;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.enums.AuthTokenPurpose;
import ec.amaicoin.mail.alert.OperationsAlert;
import ec.amaicoin.security.auth.infrastructure.PasswordHasher;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.ClientInfo;
import ec.amaicoin.web.support.PublicName;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El registro con correo y los enlaces de un solo uso (RF-AUT-03). La contraseña la define quien abre el enlace, no quien
 * escribió el correo. Pedir un enlace responde lo mismo exista o no la cuenta, también cuando se acabaron los de hoy.
 */
@Service
public class RegistrationService {

    private final SecurityDb db;
    private final LinkMailer correos;
    private final OperationsAlert avisos;
    private final PasswordPolicy politica;
    private final PasswordHasher hasher;
    private final TransactionTemplate transaccion;

    public RegistrationService(SecurityDb db, LinkMailer correos, OperationsAlert avisos, PasswordPolicy politica,
            PasswordHasher hasher, TransactionTemplate transaccion) {
        this.db = db;
        this.correos = correos;
        this.avisos = avisos;
        this.politica = politica;
        this.hasher = hasher;
        this.transaccion = transaccion;
    }

    @DbRetry
    @Transactional
    public void register(String email, String fullName, ClientInfo cliente) {
        PublicName.checkFullName(fullName);
        try {
            db.authRegisterLocal(email, fullName, cliente.ip())
                    .ifPresent(enlace -> correos.send(AuthTokenPurpose.EMAIL_VERIFY, enlace));
        } catch (DataAccessException ex) {
            if (DbErrorCode.of(ex) == DbErrorCode.AP014) {
                avisos.send("Se llenó el tope de registros por correo", """
                        Durante las próximas horas, quien quiera registrarse con su correo tendrá que entrar con Google. Si hoy \
                        no se registró tanta gente, puede ser alguien usando correos ajenos. El tope es el parámetro \
                        registration_emails_per_day.""");
            }
            throw ex;
        }
    }

    @DbRetry
    @Transactional
    public void requestLink(String email, AuthTokenPurpose proposito, ClientInfo cliente) {
        if (proposito == AuthTokenPurpose.PIN_RESET) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "El PIN se recupera desde tu cuenta");
        }
        try {
            db.authRequestLink(email, proposito, cliente.ip()).ifPresent(enlace -> correos.send(proposito, enlace));
        } catch (DataAccessException ex) {
            if (DbErrorCode.of(ex) == DbErrorCode.AP014) {
                avisos.send("Se llenó el tope de enlaces de recuperación", """
                        Durante las próximas horas nadie recibirá un enlace para restablecer o desbloquear su contraseña ni para \
                        definir otro PIN; entrar con Google sigue funcionando. Si hoy no los pidió tanta gente, puede ser alguien \
                        usando correos ajenos. El tope es el parámetro recovery_emails_per_day.""");
            }
            throw ex;
        }
    }

    public void verifyEmail(String token, String clave) {
        String hash = aceptar(clave);
        transaccion.executeWithoutResult(estado -> db.authVerifyEmail(token, hash));
    }

    public void resetPassword(String token, String clave) {
        String hash = aceptar(clave);
        transaccion.executeWithoutResult(estado -> db.authResetPassword(token, hash));
    }

    @DbRetry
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
