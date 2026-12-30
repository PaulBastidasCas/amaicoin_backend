package ec.amaicoin.gamification.ranking.application;

import ec.amaicoin.db.api.gamification.GamificationDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.enums.RankingKind;
import ec.amaicoin.domain.repository.gamification.GameLeaderboardRepository;
import ec.amaicoin.domain.repository.gamification.WeeklyLeaderboardRepository;
import ec.amaicoin.domain.view.gamification.WeeklyLeaderboardView;
import ec.amaicoin.gamification.ranking.application.Leaderboard.Entry;
import ec.amaicoin.gamification.ranking.application.Leaderboard.ScorePosition;
import ec.amaicoin.gamification.ranking.infrastructure.PodiumReader;
import ec.amaicoin.gamification.ranking.infrastructure.PodiumRow;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Los rankings (RF-GAM-03 y RF-GAM-08). De los demás estudiantes muestra solo el nombre público. */
@Service
@DbRetry
@Transactional(readOnly = true)
public class RankingService {

    private static final int PUESTOS = 100;

    private final GamificationDb db;
    private final WeeklyLeaderboardRepository compras;
    private final GameLeaderboardRepository juegos;
    private final PodiumReader podios;

    public RankingService(GamificationDb db, WeeklyLeaderboardRepository compras, GameLeaderboardRepository juegos,
            PodiumReader podios) {
        this.db = db;
        this.compras = compras;
        this.juegos = juegos;
        this.podios = podios;
    }

    /** Los puntos por compras de esta semana, de lunes a domingo. */
    public Leaderboard weekly(UUID userId) {
        List<WeeklyLeaderboardView> puestos = compras.findTopAndOwn(PUESTOS, userId);
        ScorePosition mio = puestos.stream().filter(fila -> fila.getUserId().equals(userId)).findFirst()
                .map(fila -> new ScorePosition(fila.getRankPosition(), fila.getWeeklyPoints())).orElse(null);
        return new Leaderboard(puestos.stream().limit(PUESTOS).map(fila -> new Entry(fila.getRankPosition(),
                fila.getPublicName(), fila.getWeeklyPoints(), null, fila.getUserId().equals(userId))).toList(), mio);
    }

    /** El mejor puntaje de cada estudiante esta semana, de domingo a sábado. */
    public Leaderboard game(UUID userId, String juego) {
        List<Entry> primeros = juegos.findByGame(juego).stream().map(fila -> new Entry(fila.rankPosition(),
                fila.publicName(), fila.bestScore(), fila.bestLevel(), fila.userId().equals(userId))).toList();
        return new Leaderboard(primeros, db.myGameWeek(juego)
                .map(fila -> new ScorePosition(fila.rankPosition(), fila.bestScore())).orElse(null));
    }

    /** Los ganadores de las últimas semanas. Sin juego, los del ranking de compras. */
    public List<PodiumRow> podiums(String juego) {
        return podios.findLast(juego == null ? RankingKind.WEEKLY_POINTS : RankingKind.WEEKLY_GAME, juego);
    }

    /** Los ganadores del concurso de avatares en los últimos meses. */
    public List<PodiumRow> avatarPodiums() {
        return podios.findLast(RankingKind.MONTHLY_AVATAR, null);
    }
}
