package ec.amaicoin.security.pin.api;

import ec.amaicoin.config.JwtConfig;
import ec.amaicoin.domain.enums.UserRole;
import ec.amaicoin.security.pin.application.PinService;
import ec.amaicoin.security.pin.application.PinStatus;
import ec.amaicoin.web.support.ClientInfo;
import ec.amaicoin.web.support.CurrentSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.OffsetDateTime;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PinController {

    public record Confirmation(OffsetDateTime confirmedUntil) {
    }

    private final PinService pin;

    public PinController(PinService pin) {
        this.pin = pin;
    }

    @GetMapping("/api/account/pin")
    public PinStatus status(JwtAuthenticationToken sesion) {
        return pin.status(CurrentSession.of(sesion).userId());
    }

    /** Crear el primero o cambiarlo. El de un administrador lleva 6 dígitos y también se exige en los cambios delicados. */
    @PutMapping("/api/account/pin")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void set(@Valid @RequestBody PinRequest datos, JwtAuthenticationToken sesion) {
        pin.set(CurrentSession.of(sesion).userId(), datos.pin(), esAdministrador(sesion));
    }

    @PostMapping("/api/account/pin/confirm")
    public Confirmation confirm(@Valid @RequestBody PinRequest datos, JwtAuthenticationToken sesion,
            HttpServletRequest request) {
        return new Confirmation(pin.confirm(CurrentSession.of(sesion).userId(), datos.pin(), esAdministrador(sesion),
                ClientInfo.of(request)));
    }

    /** «Olvidé mi PIN». El de un administrador lo quita otro, en /api/admin/users/{id}/pin. */
    @PostMapping("/api/account/pin/reset-link")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void requestReset(JwtAuthenticationToken sesion, HttpServletRequest request) {
        pin.requestReset(CurrentSession.of(sesion).userId(), ClientInfo.of(request));
    }

    /** No pide sesión: el enlace puede abrirse en otro navegador y su token ya dice de quién es. */
    @PostMapping("/api/auth/reset-pin")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset(@Valid @RequestBody NewPinRequest datos) {
        pin.reset(datos.token(), datos.pin());
    }

    private static boolean esAdministrador(JwtAuthenticationToken sesion) {
        return UserRole.ADMIN.name().equals(sesion.getToken().getClaimAsString(JwtConfig.ROLE));
    }
}
