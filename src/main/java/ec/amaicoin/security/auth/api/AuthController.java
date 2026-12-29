package ec.amaicoin.security.auth.api;

import ec.amaicoin.security.auth.application.AuthService;
import ec.amaicoin.security.auth.application.RegistrationService;
import ec.amaicoin.security.session.api.SessionResponder;
import ec.amaicoin.security.session.api.SessionResponse;
import ec.amaicoin.web.support.ClientInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService ingreso;
    private final RegistrationService registro;
    private final SessionResponder respuesta;

    public AuthController(AuthService ingreso, RegistrationService registro, SessionResponder respuesta) {
        this.ingreso = ingreso;
        this.registro = registro;
        this.respuesta = respuesta;
    }

    @PostMapping("/google")
    public ResponseEntity<SessionResponse> google(@Valid @RequestBody GoogleLoginRequest datos, HttpServletRequest request) {
        return respuesta.deliver(ingreso.loginWithGoogle(datos.idToken(), ClientInfo.of(request)));
    }

    @PostMapping("/login")
    public ResponseEntity<SessionResponse> login(@Valid @RequestBody PasswordLoginRequest datos,
            HttpServletRequest request) {
        return respuesta.deliver(ingreso.loginWithPassword(datos.email(), datos.password(), ClientInfo.of(request)));
    }

    /** Responde 202 exista o no la cuenta, y en el mismo tiempo: si corresponde, llega un correo. */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void register(@Valid @RequestBody RegisterRequest datos, HttpServletRequest request) {
        SameTime.run(() -> registro.register(datos.email(), datos.fullName().strip(), ClientInfo.of(request)));
    }

    /** Responde 202 exista o no la cuenta, y en el mismo tiempo: si corresponde, llega un correo. */
    @PostMapping("/links")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void requestLink(@Valid @RequestBody LinkRequest datos, HttpServletRequest request) {
        SameTime.run(() -> registro.requestLink(datos.email(), datos.purpose(), ClientInfo.of(request)));
    }

    @PostMapping("/verify-email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verifyEmail(@Valid @RequestBody NewPasswordRequest datos) {
        registro.verifyEmail(datos.token(), datos.password());
    }

    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Valid @RequestBody NewPasswordRequest datos) {
        registro.resetPassword(datos.token(), datos.password());
    }

    @PostMapping("/unlock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlock(@Valid @RequestBody TokenRequest datos) {
        registro.unlock(datos.token());
    }
}
