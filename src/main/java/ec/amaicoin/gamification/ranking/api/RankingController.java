package ec.amaicoin.gamification.ranking.api;

import ec.amaicoin.gamification.ranking.application.Leaderboard;
import ec.amaicoin.gamification.ranking.application.RankingService;
import ec.amaicoin.gamification.ranking.infrastructure.PodiumRow;
import ec.amaicoin.web.support.CurrentSession;
import java.util.List;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/student/rankings")
public class RankingController {

    private final RankingService rankings;

    public RankingController(RankingService rankings) {
        this.rankings = rankings;
    }

    @GetMapping("/weekly")
    public Leaderboard weekly(JwtAuthenticationToken sesion) {
        return rankings.weekly(CurrentSession.of(sesion).userId());
    }

    @GetMapping("/games/{code}")
    public Leaderboard game(@PathVariable String code, JwtAuthenticationToken sesion) {
        return rankings.game(CurrentSession.of(sesion).userId(), code);
    }

    @GetMapping("/podiums")
    public List<PodiumRow> podiums(@RequestParam(required = false) String game) {
        return rankings.podiums(game);
    }

    @GetMapping("/podiums/avatar")
    public List<PodiumRow> avatarPodiums() {
        return rankings.avatarPodiums();
    }
}
