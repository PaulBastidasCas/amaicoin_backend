package ec.amaicoin.economy.referral.api;

import ec.amaicoin.economy.referral.application.ReferralService;
import ec.amaicoin.economy.referral.infrastructure.ReferralInfo;
import ec.amaicoin.web.support.CurrentSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/student/referral")
public class ReferralController {

    public record Referrer(@NotBlank @Size(max = 20) String code) {
    }

    private final ReferralService referidos;

    public ReferralController(ReferralService referidos) {
        this.referidos = referidos;
    }

    @GetMapping
    public ReferralInfo get(JwtAuthenticationToken sesion) {
        return referidos.get(CurrentSession.of(sesion).userId());
    }

    /** El código de quien lo invitó. */
    @PutMapping("/referrer")
    public ReferralInfo setReferrer(@Valid @RequestBody Referrer datos, JwtAuthenticationToken sesion) {
        return referidos.setReferrer(CurrentSession.of(sesion).userId(), datos.code());
    }
}
