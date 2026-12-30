package ec.amaicoin.security.auth.application;

import ec.amaicoin.db.actor.TransactionActor;
import ec.amaicoin.db.api.security.SecurityDb;
import ec.amaicoin.db.error.DbErrorCode;
import ec.amaicoin.domain.enums.AuthTokenPurpose;
import ec.amaicoin.security.auth.infrastructure.GoogleIdTokenVerifier;
import ec.amaicoin.security.auth.infrastructure.GoogleIdentity;
import ec.amaicoin.security.auth.infrastructure.PasswordHasher;
import ec.amaicoin.security.session.application.OpenedSession;
import ec.amaicoin.security.session.application.SessionService;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.ClientInfo;
import ec.amaicoin.web.support.PublicName;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Los ingresos. Consultar a Google y comparar la contraseña tardan: se hacen fuera de las transacciones, para no retener
 * una conexión.
 */
@Service
public class AuthService {

    private record Resultado(String estado, OpenedSession sesion) {
    }

    /** Lo que responde la base a una cuenta que ya no puede entrar. */
    private static final Set<DbErrorCode> RECHAZOS = EnumSet.of(DbErrorCode.AP003, DbErrorCode.AP019, DbErrorCode.AP020);

    private final GoogleIdTokenVerifier google;
    private final PasswordHasher hasher;
    private final LinkMailer correos;
    private final SecurityDb db;
    private final TransactionActor actor;
    private final SessionService sesiones;
    private final TransactionTemplate transaccion;

    public AuthService(GoogleIdTokenVerifier google, PasswordHasher hasher, LinkMailer correos, SecurityDb db,
            TransactionActor actor, SessionService sesiones, TransactionTemplate transaccion) {
        this.google = google;
        this.hasher = hasher;
        this.correos = correos;
        this.db = db;
        this.actor = actor;
        this.sesiones = sesiones;
        this.transaccion = transaccion;
    }

    public OpenedSession loginWithGoogle(String idToken, ClientInfo cliente) {
        GoogleIdentity cuenta = google.verify(idToken);
        Resultado resultado = transaccion.execute(estado -> registrar(cuenta, cliente));
        if (resultado.sesion() == null) {
            throw rechazo(resultado.estado());          // ya confirmada: el intento fallido queda registrado
        }
        return resultado.sesion();
    }

    /**
     * Cualquier rechazo responde lo mismo: contraseña incorrecta, bloqueada, sin confirmar, de un administrador o cuenta
     * que no existe. Así nadie averigua qué correos están registrados.
     */
    public OpenedSession loginWithPassword(String email, String clave, ClientInfo cliente) {
        SecurityDb.PasswordMaterial cuenta = transaccion.execute(estado -> db.authPasswordLoginMaterial(email));
        if (hasher.matches(clave, cuenta.hash())) {
            try {
                return transaccion.execute(estado -> abrir(cuenta.userId(), cliente));
            } catch (DataAccessException ex) {
                if (!RECHAZOS.contains(DbErrorCode.of(ex))) {
                    throw ex;
                }                                       // se bloqueó o se desactivó mientras se comparaba
            }
        } else {
            String motivo = "OK".equals(cuenta.status()) ? "BAD_PASSWORD" : cuenta.status();
            transaccion.executeWithoutResult(estado ->
                    db.authRegisterLoginFailure(email, motivo, cliente.ip(), cliente.userAgent())
                            .ifPresent(enlace -> correos.send(AuthTokenPurpose.ACCOUNT_UNLOCK, enlace)));
        }
        throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                "Correo o contraseña incorrectos. Si fallaste varias veces, espera unos minutos o revisa tu correo");
    }

    private OpenedSession abrir(UUID userId, ClientInfo cliente) {
        long intento = db.authRegisterLoginSuccess(userId, cliente.ip(), cliente.userAgent());
        actor.declare(userId);
        return sesiones.open(userId, intento, cliente);
    }

    private Resultado registrar(GoogleIdentity cuenta, ClientInfo cliente) {
        SecurityDb.GoogleLogin ingreso = db.authGoogleLogin(cuenta.sub(), cuenta.email(), cuenta.emailVerified(),
                PublicName.fromGoogle(cuenta.name()), cuenta.hostedDomain(), cliente.ip(), cliente.userAgent());
        if (ingreso.userId() == null) {
            return new Resultado(ingreso.status(), null);
        }
        actor.declare(ingreso.userId());
        return new Resultado(ingreso.status(), sesiones.open(ingreso.userId(), ingreso.loginAttemptId(), cliente));
    }

    private static ApiException rechazo(String estado) {
        return switch (estado) {
            case "INACTIVE" -> new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_INACTIVE",
                    "Tu cuenta está desactivada: habla con el administrador");
            case "DOMAIN" -> new ApiException(HttpStatus.FORBIDDEN, "EMAIL_DOMAIN_NOT_ALLOWED",
                    "Ingresa con el correo de tu institución");
            case "UNVERIFIED" -> new ApiException(HttpStatus.FORBIDDEN, "GOOGLE_EMAIL_UNVERIFIED",
                    "Google todavía no ha verificado ese correo");
            case "CONFLICT" -> new ApiException(HttpStatus.CONFLICT, "EMAIL_LINKED_TO_ANOTHER_GOOGLE",
                    "Ese correo ya está unido a otra cuenta de Google");
            case "LINK_REQUIRED" -> new ApiException(HttpStatus.CONFLICT, "GOOGLE_LINK_REQUIRED",
                    "Ya tienes una cuenta con ese correo: ingresa con tu contraseña y une Google desde tu perfil");
            default -> throw new IllegalStateException("Estado de ingreso desconocido: " + estado);
        };
    }
}
