package ec.amaicoin.gamification.reward.api;

import ec.amaicoin.gamification.reward.application.RewardService;
import ec.amaicoin.gamification.reward.infrastructure.PhysicalReward;
import ec.amaicoin.web.support.CurrentSession;
import java.util.List;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/student/rewards")
public class RewardController {

    private final RewardService premios;

    public RewardController(RewardService premios) {
        this.premios = premios;
    }

    @GetMapping
    public List<PhysicalReward> list(JwtAuthenticationToken sesion) {
        return premios.list(CurrentSession.of(sesion).userId());
    }
}
