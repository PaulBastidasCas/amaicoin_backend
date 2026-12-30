package ec.amaicoin.gamification.code.api;

import ec.amaicoin.db.api.gamification.RedeemedCodeRow;
import ec.amaicoin.gamification.code.application.CodeService;
import ec.amaicoin.web.ratelimit.UserRateLimiter;
import ec.amaicoin.web.support.CurrentSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/student/codes")
public class CodeController {

    public record Redemption(@NotBlank @Size(max = 60) String code) {
    }

    private final CodeService codigos;
    private final UserRateLimiter limite;

    public CodeController(CodeService codigos, UserRateLimiter limite) {
        this.codigos = codigos;
        this.limite = limite;
    }

    @PostMapping("/redeem")
    public RedeemedCodeRow redeem(@Valid @RequestBody Redemption datos, JwtAuthenticationToken sesion) {
        UUID estudiante = CurrentSession.of(sesion).userId();
        limite.check(estudiante, UserRateLimiter.Use.REDEEM_CODE);
        return codigos.redeem(estudiante, datos.code());
    }
}
