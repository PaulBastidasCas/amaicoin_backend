package ec.amaicoin.security.pin.application;

import ec.amaicoin.db.api.security.SecurityDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.security.AppUser;
import ec.amaicoin.domain.enums.AuthTokenPurpose;
import ec.amaicoin.domain.repository.security.AppUserRepository;
import ec.amaicoin.security.auth.application.LinkMailer;
import ec.amaicoin.security.auth.infrastructure.PasswordHasher;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.ClientInfo;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * El PIN de la billetera (RF-AUT-05), que para un administrador es el de los cambios delicados (RF-AUT-05.8). Los intentos, el
 * bloqueo y cuánto dura la confirmación los lleva la base; aquí solo se calcula y se compara el hash, fuera de las transacciones.
 */
@Service
public class PinService {

    private final SecurityDb db;
    private final PasswordHasher hasher;
    private final LinkMailer correos;
    private final AppUserRepository usuarios;
    private final TransactionTemplate transaccion;

    public PinService(SecurityDb db, PasswordHasher hasher, LinkMailer correos, AppUserRepository usuarios,
            TransactionTemplate transaccion) {
        this.db = db;
        this.hasher = hasher;
        this.correos = correos;
        this.usuarios = usuarios;
        this.transaccion = transaccion;
    }

    @DbRetry
    @Transactional(readOnly = true)
    public PinStatus status(UUID userId) {
        SecurityDb.PinSecurity estado = db.walletSecurityStatus(userId);
        return new PinStatus(estado.hasPin(), estado.pinLocked(), estado.stepUpUntil(), db.recentLogin());
    }

    /** El primero exige haber ingresado hace poco; cambiarlo, haber confirmado el actual. */
    public void set(UUID userId, String pin, boolean admin) {
        if (admin) {
            PinPolicy.checkAdmin(pin);
        } else {
            PinPolicy.check(pin);
        }
        String hash = hasher.hash(pin);
        transaccion.executeWithoutResult(estado -> db.authSetPin(userId, hash));
    }

    /** Comprueba el PIN y devuelve hasta cuándo vale la confirmación. */
    public OffsetDateTime confirm(UUID userId, String pin, boolean admin, ClientInfo cliente) {
        SecurityDb.PinMaterial guardado = transaccion.execute(estado -> db.authPinMaterial(userId));
        switch (guardado.status()) {
            case "NO_PIN" -> throw new ApiException(HttpStatus.PRECONDITION_REQUIRED, "AP018",
                    admin ? "Primero crea tu PIN de administrador" : "Primero crea el PIN de tu billetera");
            case "LOCKED" -> throw bloqueado(admin);
            default -> { }
        }
        if (hasher.matches(pin, guardado.hash())) {
            return transaccion.execute(estado -> db.authRegisterPinSuccess(userId));
        }
        // Se confirma antes de responder: el intento fallido queda contado.
        SecurityDb.PinFailure fallo = transaccion.execute(estado -> registrarFallo(userId, cliente));
        if (fallo.locked()) {
            throw bloqueado(admin);
        }
        throw new ApiException(HttpStatus.FORBIDDEN, "WRONG_PIN", fallo.attemptsLeft() == 1
                ? "PIN incorrecto: te queda 1 intento" : "PIN incorrecto: te quedan " + fallo.attemptsLeft() + " intentos");
    }

    /** Envía a su correo un enlace para definir otro PIN. Si todavía no tiene uno o es administrador, no llega nada. */
    @DbRetry
    @Transactional
    public void requestReset(UUID userId, ClientInfo cliente) {
        String email = usuarios.findById(userId).map(AppUser::getEmail).orElseThrow();
        db.authRequestLink(email, AuthTokenPurpose.PIN_RESET, cliente.ip())
                .ifPresent(enlace -> correos.send(AuthTokenPurpose.PIN_RESET, enlace));
    }

    /** Si el PIN no sirve, el enlace no se gasta. */
    public void reset(String token, String pin) {
        PinPolicy.check(pin);
        String hash = hasher.hash(pin);
        transaccion.executeWithoutResult(estado -> db.authResetPin(token, hash));
    }

    private SecurityDb.PinFailure registrarFallo(UUID userId, ClientInfo cliente) {
        SecurityDb.PinFailure fallo = db.authRegisterPinFailure(userId, cliente.ip());
        if (fallo.unlockToken() != null) {
            correos.send(AuthTokenPurpose.PIN_RESET, new SecurityDb.IssuedLink(userId, fallo.unlockToken()));
        }
        return fallo;
    }

    private static ApiException bloqueado(boolean admin) {
        return new ApiException(HttpStatus.LOCKED, "AP019", admin
                ? "Tu PIN está bloqueado: espera unos minutos o pide a otro administrador que lo desbloquee"
                : "Tu PIN está bloqueado: usa el enlace que enviamos a tu correo para definir otro");
    }
}
