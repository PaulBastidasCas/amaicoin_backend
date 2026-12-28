package ec.amaicoin.security.privacy.api;

import ec.amaicoin.security.privacy.application.PrivacyService;
import ec.amaicoin.security.privacy.infrastructure.PendingMatters;
import ec.amaicoin.web.support.CurrentSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/privacy")
public class PrivacyController {

    /** {@code email}: el de la cuenta, como confirmación. {@code balanceNote}: cómo se liquidaron sus monedas, si tenía. */
    public record Deletion(@NotBlank @Size(max = 255) String email, @Size(max = 200) String balanceNote) {
    }

    private final PrivacyService privacidad;

    public PrivacyController(PrivacyService privacidad) {
        this.privacidad = privacidad;
    }

    /** Lo que tiene pendiente esa cuenta. Conviene mirarlo antes de eliminarla. */
    @GetMapping("/{userId}")
    public PendingMatters pending(@PathVariable UUID userId) {
        return privacidad.pending(userId);
    }

    @PostMapping("/{userId}/anonymize")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void anonymize(@PathVariable UUID userId, @Valid @RequestBody Deletion datos,
            JwtAuthenticationToken sesion) {
        privacidad.anonymize(CurrentSession.of(sesion).userId(), userId, datos.email(), datos.balanceNote());
    }
}
