package ec.amaicoin.security.auth.api;

import ec.amaicoin.security.auth.application.AuthService;
import ec.amaicoin.security.session.api.SessionResponder;
import ec.amaicoin.security.session.api.SessionResponse;
import ec.amaicoin.web.support.ClientInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService ingreso;
    private final SessionResponder respuesta;

    public AuthController(AuthService ingreso, SessionResponder respuesta) {
        this.ingreso = ingreso;
        this.respuesta = respuesta;
    }

    @PostMapping("/google")
    public ResponseEntity<SessionResponse> google(@Valid @RequestBody GoogleLoginRequest datos, HttpServletRequest request) {
        return respuesta.deliver(ingreso.loginWithGoogle(datos.idToken(), ClientInfo.of(request)));
    }
}
