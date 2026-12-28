package ec.amaicoin.economy.compliance.api;

import ec.amaicoin.economy.compliance.application.PauseService;
import ec.amaicoin.web.support.CurrentSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PauseController {

    public record NewPause(@NotNull @Min(1) @Max(365) Integer days) {
    }

    /** Sin {@code pausedUntil}, no hay una pausa. */
    public record Pause(OffsetDateTime pausedUntil) {
    }

    private final PauseService pausas;

    public PauseController(PauseService pausas) {
        this.pausas = pausas;
    }

    @GetMapping("/api/student/pause")
    public Pause get(JwtAuthenticationToken sesion) {
        return new Pause(pausas.until(CurrentSession.of(sesion).userId()));
    }

    /** No se puede acortar: la PWA debe advertirlo antes. */
    @PostMapping("/api/student/pause")
    public Pause pause(@Valid @RequestBody NewPause datos, JwtAuthenticationToken sesion) {
        return new Pause(pausas.pause(CurrentSession.of(sesion).userId(), datos.days()));
    }

    @DeleteMapping("/api/admin/users/{userId}/pause")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void lift(@PathVariable UUID userId) {
        pausas.lift(userId);
    }
}
