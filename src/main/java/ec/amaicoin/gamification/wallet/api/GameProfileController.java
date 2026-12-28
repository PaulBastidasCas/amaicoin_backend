package ec.amaicoin.gamification.wallet.api;

import ec.amaicoin.gamification.wallet.application.GameProfile;
import ec.amaicoin.gamification.wallet.application.GameProfileService;
import ec.amaicoin.gamification.wallet.application.WonPrize;
import ec.amaicoin.web.support.CurrentSession;
import ec.amaicoin.web.support.PageResponse;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/student/game-profile")
public class GameProfileController {

    private final GameProfileService perfil;

    public GameProfileController(GameProfileService perfil) {
        this.perfil = perfil;
    }

    @GetMapping
    public GameProfile get(JwtAuthenticationToken sesion) {
        return perfil.get(CurrentSession.of(sesion).userId());
    }

    @GetMapping("/prizes")
    public PageResponse<WonPrize> prizes(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size, JwtAuthenticationToken sesion) {
        return perfil.prizes(CurrentSession.of(sesion).userId(), PageResponse.request(page, size));
    }
}
