package ec.amaicoin.security.account.application;

import ec.amaicoin.db.api.DbApi;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.security.AppUser;
import ec.amaicoin.domain.entity.security.UserSession;
import ec.amaicoin.domain.enums.AuthTokenPurpose;
import ec.amaicoin.domain.enums.UserRole;
import ec.amaicoin.domain.repository.security.AppUserRepository;
import ec.amaicoin.domain.repository.security.UserSessionRepository;
import ec.amaicoin.security.auth.application.LinkMailer;
import ec.amaicoin.security.auth.application.PasswordPolicy;
import ec.amaicoin.security.auth.infrastructure.GoogleIdTokenVerifier;
import ec.amaicoin.security.auth.infrastructure.GoogleIdentity;
import ec.amaicoin.security.auth.infrastructure.PasswordHasher;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.ClientInfo;
import ec.amaicoin.web.support.CurrentSession;
import ec.amaicoin.web.support.PublicName;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * La propia cuenta (RF-AUT-01.5, RF-AUT-01.6, RF-AUT-01.9 y RF-AUT-03.10). Consultar a Google y comparar la contraseña
 * tardan: se hacen fuera de las transacciones.
 */
@Service
public class AccountService {

    private final DbApi db;
    private final AppUserRepository usuarios;
    private final UserSessionRepository sesiones;
    private final PasswordPolicy politica;
    private final PasswordHasher hasher;
    private final GoogleIdTokenVerifier google;
    private final LinkMailer correos;
    private final TransactionTemplate transaccion;

    public AccountService(DbApi db, AppUserRepository usuarios, UserSessionRepository sesiones, PasswordPolicy politica,
            PasswordHasher hasher, GoogleIdTokenVerifier google, LinkMailer correos, TransactionTemplate transaccion) {
        this.db = db;
        this.usuarios = usuarios;
        this.sesiones = sesiones;
        this.politica = politica;
        this.hasher = hasher;
        this.google = google;
        this.correos = correos;
        this.transaccion = transaccion;
    }

    @DbRetry
    @Transactional(readOnly = true)
    public Profile get(UUID userId) {
        return Profile.of(buscar(userId));
    }

    @DbRetry
    @Transactional
    public Profile update(UUID userId, ProfileData datos) {
        AppUser usuario = buscar(userId);
        if (usuario.getRole() == UserRole.STUDENT) {              // el del personal no lo ve nadie más
            PublicName.checkFullName(datos.fullName());
        }
        usuario.setFullName(datos.fullName().strip());
        usuario.setDisplayName(PublicName.alias(datos.displayName()));
        String cedula = textoONada(datos.cedula());
        if (cedula != null) {
            Cedula.check(cedula);
            usuario.setCedula(cedula);
        }
        usuarios.flush();
        return Profile.of(usuario);
    }

    /** Cierra las sesiones de los demás dispositivos. */
    public void changePassword(CurrentSession sesion, String actual, String nueva, ClientInfo cliente) {
        politica.check(nueva);
        comprobarClave(sesion.userId(), actual, cliente);
        String hash = hasher.hash(nueva);
        transaccion.executeWithoutResult(estado -> db.authChangePassword(sesion.userId(), hash,
                sesiones.findOpenInFamily(sesion.familyId()).map(UserSession::getId).orElse(null)));
    }

    /** @param clave su contraseña; puede faltar si ingresó con ella hace menos de 5 minutos */
    public Profile linkGoogle(UUID userId, String idToken, String clave, ClientInfo cliente) {
        GoogleIdentity cuenta = google.verify(idToken);
        if (clave != null) {
            comprobarClave(userId, clave, cliente);
            transaccion.executeWithoutResult(estado ->
                    db.authRegisterLoginSuccess(userId, cliente.ip(), cliente.userAgent()));
        }
        transaccion.executeWithoutResult(estado ->
                db.authLinkGoogle(userId, cuenta.sub(), cuenta.email(), cuenta.emailVerified()));
        return transaccion.execute(estado -> Profile.of(buscar(userId)));
    }

    /** Los fallos cuentan igual que al ingresar: al tercero, la contraseña se bloquea unos minutos. */
    private void comprobarClave(UUID userId, String clave, ClientInfo cliente) {
        String email = transaccion.execute(estado -> buscar(userId).getEmail());
        DbApi.PasswordMaterial guardada = transaccion.execute(estado -> db.authPasswordLoginMaterial(email));
        switch (guardada.status()) {
            case "OK" -> { }
            case "LOCKED" -> throw new ApiException(HttpStatus.LOCKED, "AP019",
                    "Tu contraseña está bloqueada por intentos fallidos: espera unos minutos o revisa tu correo");
            case "GOOGLE_ONLY" -> throw new ApiException(HttpStatus.CONFLICT, "GOOGLE_ONLY",
                    "Un administrador entra solo con Google");
            default -> throw new ApiException(HttpStatus.CONFLICT, "NO_PASSWORD",
                    "Tu cuenta no tiene contraseña: para crear una, pide el enlace de «Olvidé mi contraseña»");
        }
        if (hasher.matches(clave, guardada.hash())) {
            return;
        }
        // Se confirma antes de responder: el intento fallido queda contado.
        transaccion.executeWithoutResult(estado ->
                db.authRegisterLoginFailure(email, "BAD_PASSWORD", cliente.ip(), cliente.userAgent())
                        .ifPresent(enlace -> correos.send(AuthTokenPurpose.ACCOUNT_UNLOCK, enlace)));
        throw new ApiException(HttpStatus.FORBIDDEN, "WRONG_PASSWORD", "Tu contraseña actual no es esa");
    }

    private AppUser buscar(UUID userId) {
        return usuarios.findById(userId).orElseThrow();
    }

    private static String textoONada(String texto) {
        return texto == null || texto.isBlank() ? null : texto.strip();
    }
}
