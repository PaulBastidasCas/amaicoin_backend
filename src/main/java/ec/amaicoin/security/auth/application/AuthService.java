package ec.amaicoin.security.auth.application;

import ec.amaicoin.db.actor.TransactionActor;
import ec.amaicoin.db.api.DbApi;
import ec.amaicoin.security.auth.infrastructure.GoogleIdTokenVerifier;
import ec.amaicoin.security.auth.infrastructure.GoogleIdentity;
import ec.amaicoin.security.session.application.OpenedSession;
import ec.amaicoin.security.session.application.SessionService;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.ClientInfo;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Los ingresos. Google se consulta antes de abrir la transacción, para no retener una conexión mientras responde. */
@Service
public class AuthService {

    private record Resultado(String estado, OpenedSession sesion) {
    }

    private final GoogleIdTokenVerifier google;
    private final DbApi db;
    private final TransactionActor actor;
    private final SessionService sesiones;
    private final TransactionTemplate transaccion;

    public AuthService(GoogleIdTokenVerifier google, DbApi db, TransactionActor actor, SessionService sesiones,
            TransactionTemplate transaccion) {
        this.google = google;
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

    private Resultado registrar(GoogleIdentity cuenta, ClientInfo cliente) {
        DbApi.GoogleLogin ingreso = db.authGoogleLogin(cuenta.sub(), cuenta.email(), cuenta.emailVerified(),
                cuenta.name(), cuenta.hostedDomain(), cliente.ip(), cliente.userAgent());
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
