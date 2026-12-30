package ec.amaicoin.gamification.roulette.api;

import ec.amaicoin.db.api.gamification.SpinRow;
import ec.amaicoin.gamification.roulette.application.PastSpin;
import ec.amaicoin.gamification.roulette.application.PrizeOdds;
import ec.amaicoin.gamification.roulette.application.RouletteService;
import ec.amaicoin.web.support.CurrentSession;
import ec.amaicoin.web.support.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/student/roulette")
public class RouletteController {

    /** {@code extra}: usar un giro ganado en lugar del gratis. Se dice siempre, para no gastarlo sin querer. */
    public record Spin(@NotNull Boolean extra) {
    }

    private final RouletteService ruleta;

    public RouletteController(RouletteService ruleta) {
        this.ruleta = ruleta;
    }

    @GetMapping("/odds")
    public List<PrizeOdds> odds() {
        return ruleta.odds();
    }

    @PostMapping("/spin")
    public SpinRow spin(@Valid @RequestBody Spin datos, JwtAuthenticationToken sesion) {
        return ruleta.spin(CurrentSession.of(sesion).userId(), datos.extra());
    }

    @GetMapping("/spins")
    public PageResponse<PastSpin> history(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size, JwtAuthenticationToken sesion) {
        return ruleta.history(CurrentSession.of(sesion).userId(), PageResponse.request(page, size));
    }
}
