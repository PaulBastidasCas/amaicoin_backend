package ec.amaicoin.economy.compliance.api;

import ec.amaicoin.economy.compliance.application.ConsentService;
import ec.amaicoin.economy.compliance.application.ConsentStatus;
import ec.amaicoin.web.support.CurrentSession;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/student/consents")
public class ConsentController {

    private final ConsentService aceptaciones;

    public ConsentController(ConsentService aceptaciones) {
        this.aceptaciones = aceptaciones;
    }

    @GetMapping
    public List<ConsentStatus> list(JwtAuthenticationToken sesion) {
        return aceptaciones.list(CurrentSession.of(sesion).userId());
    }

    @PutMapping("/{code}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void accept(@PathVariable String code, JwtAuthenticationToken sesion) {
        aceptaciones.accept(CurrentSession.of(sesion).userId(), code);
    }
}
