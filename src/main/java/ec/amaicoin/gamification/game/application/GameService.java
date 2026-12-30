package ec.amaicoin.gamification.game.application;

import ec.amaicoin.db.api.CommonDb;
import ec.amaicoin.db.api.gamification.GameLevelRow;
import ec.amaicoin.db.api.gamification.GamificationDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.enums.GameDifficulty;
import ec.amaicoin.domain.enums.GameSessionStatus;
import ec.amaicoin.domain.repository.gamification.GameSessionRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Las partidas del estudiante (RF-GAM-06). El juego corre en el teléfono, así que su resultado no es de fiar: la base lo
 * compara con el tiempo que pasó, la meta y el puntaje creíble de cada nivel.
 */
@Service
@DbRetry
@Transactional
public class GameService {

    private final GamificationDb db;
    private final CommonDb comun;
    private final GameSessionRepository partidas;

    public GameService(GamificationDb db, CommonDb comun, GameSessionRepository partidas) {
        this.db = db;
        this.comun = comun;
        this.partidas = partidas;
    }

    @Transactional(readOnly = true)
    public List<GameInfo> list(UUID userId) {
        List<GameLevelRow> niveles = db.gameLevels();
        boolean faltaCompra = db.gamesNeedPurchase(userId);
        return db.games().stream().map(juego -> GameInfo.of(juego, faltaCompra, niveles)).toList();
    }

    /** La partida sin terminar, por si se cerró la PWA a la mitad. */
    @Transactional(readOnly = true)
    public Optional<RunningGame> current(UUID userId) {
        return partidas.findByUserIdAndStatusAndExpiresAtAfter(userId, GameSessionStatus.STARTED, comun.now())
                .map(RunningGame::of);
    }

    /** @param nivel sin él, el más alto que abrió esta semana */
    public RunningGame start(UUID userId, String juego, GameDifficulty nivel) {
        return RunningGame.of(db.startGame(userId, juego, nivel));
    }

    /** @param detalle lo propio de cada juego, en JSON y sin datos personales, o {@code null} */
    public GameResult finish(UUID userId, UUID sessionId, boolean gano, int puntaje, Integer corazones, String detalle) {
        return GameResult.of(db.finishGame(sessionId, userId, gano, puntaje, corazones, detalle));
    }

    /** Cuenta como perdida. */
    public GameResult abandon(UUID userId, UUID sessionId) {
        return GameResult.of(db.abandonGame(sessionId, userId));
    }
}
