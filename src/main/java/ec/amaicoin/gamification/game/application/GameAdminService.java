package ec.amaicoin.gamification.game.application;

import ec.amaicoin.db.api.CommonDb;
import ec.amaicoin.db.api.gamification.GamificationDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.gamification.Game;
import ec.amaicoin.domain.entity.gamification.GameLevel;
import ec.amaicoin.domain.enums.GameDifficulty;
import ec.amaicoin.domain.repository.gamification.GameLevelRepository;
import ec.amaicoin.domain.repository.gamification.GameRepository;
import ec.amaicoin.gamification.game.infrastructure.GameReviewReader;
import ec.amaicoin.gamification.game.infrastructure.GameUsage;
import ec.amaicoin.gamification.game.infrastructure.PlayerToReview;
import ec.amaicoin.gamification.game.infrastructure.SessionToReview;
import ec.amaicoin.web.error.ApiException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Los juegos del administrador (RF-GAM-07). No se borran ni cambian de código, porque sus partidas y podios lo citan: se
 * apagan. Una partida empezada se juzga con las reglas que tenía.
 */
@Service
@DbRetry
@Transactional
public class GameAdminService {

    private final GamificationDb db;
    private final CommonDb comun;
    private final GameRepository juegos;
    private final GameLevelRepository niveles;
    private final GameReviewReader revision;

    public GameAdminService(GamificationDb db, CommonDb comun, GameRepository juegos, GameLevelRepository niveles,
            GameReviewReader revision) {
        this.db = db;
        this.comun = comun;
        this.juegos = juegos;
        this.niveles = niveles;
        this.revision = revision;
    }

    @Transactional(readOnly = true)
    public List<GameDetail> list() {
        return juegos.findAllByOrderBySortOrderAscNameAsc().stream().map(this::detalle).toList();
    }

    /** La base le crea sus tres niveles, sin premio. */
    public GameDetail create(GameData datos) {
        if (juegos.existsById(datos.code())) {
            throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE", "Ya hay un juego con ese código");
        }
        return guardar(new Game(datos.code(), datos.name()), datos);
    }

    public GameDetail update(String code, GameData datos) {
        if (!code.equals(datos.code())) {
            throw new ApiException(HttpStatus.CONFLICT, "GAME_CODE_IMMUTABLE", "El código de un juego no cambia");
        }
        Game juego = buscar(code);
        comprobarVersion(datos.version(), juego.getVersion());
        return guardar(juego, datos);
    }

    /** Guarda juntos los niveles recibidos: así un nivel nunca queda pagando menos que uno más fácil. */
    public GameDetail updateLevels(String code, List<LevelData> cambios) {
        Game juego = buscar(code);
        Map<GameDifficulty, GameLevel> actuales = niveles.findByGameCodeOrderByLevel(code).stream()
                .collect(Collectors.toMap(GameLevel::getLevel, Function.identity()));
        for (LevelData datos : cambios) {
            GameLevel nivel = actuales.get(datos.level());
            comprobarVersion(datos.version(), nivel.getVersion());
            copiar(datos, nivel);
            niveles.save(nivel);
        }
        comun.checkDeferredRules();
        return detalle(juego);
    }

    /** Uso de cada nivel en los últimos días, para calibrar sus reglas. */
    @Transactional(readOnly = true)
    public List<GameUsage> usage(int dias) {
        return revision.usage(dias);
    }

    /** Partidas con un puntaje imposible o cerca del límite. Conviene mirarlas antes del cierre del domingo. */
    @Transactional(readOnly = true)
    public List<SessionToReview> sessionsToReview(int dias) {
        return revision.sessions(dias);
    }

    /** Quien gana casi siempre en los niveles medio y difícil. */
    @Transactional(readOnly = true)
    public List<PlayerToReview> playersToReview(int dias) {
        return revision.players(dias);
    }

    /** Saca la partida del ranking. No quita las monedas que ya ganó ni cambia un podio cerrado. */
    public void voidSession(UUID sessionId, String nota) {
        db.voidGameSession(sessionId, nota);
    }

    /** Devuelve al estudiante al nivel fácil, sin racha. Sus corazones no se tocan. */
    public void resetPlayer(String code, UUID userId, String nota) {
        db.resetGameProgress(userId, code, nota);
    }

    private Game buscar(String code) {
        return juegos.findById(code).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "GAME_NOT_FOUND", "Ese juego no existe"));
    }

    private static void comprobarVersion(Long leida, long actual) {
        if (!Objects.equals(leida, actual)) {
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT",
                    "Alguien cambió este juego mientras lo editabas: vuelve a cargarlo");
        }
    }

    private GameDetail detalle(Game juego) {
        return GameDetail.of(juego, niveles.findByGameCodeOrderByLevel(juego.getCode()));
    }

    private GameDetail guardar(Game juego, GameData datos) {
        juego.setName(datos.name().strip());
        juego.setDescription(datos.description());
        juego.setImageUrl(datos.imageUrl());
        juego.setSortOrder(datos.sortOrder());
        juego.setActive(datos.active());
        juego.setDailyHearts(datos.dailyHearts());
        juego.setMaxSessionsPerDay(datos.maxSessionsPerDay());
        juego.setRankingTopN(datos.rankingTopN());
        juego.setRankingRewardProductId(datos.rankingRewardProductId());
        juego.setRankingRewardQuantity(datos.rankingRewardQuantity());
        juego.setRankingRewardTc(datos.rankingRewardTc());
        return detalle(juegos.save(juego));
    }

    private static void copiar(LevelData datos, GameLevel nivel) {
        nivel.setRoundSeconds(datos.roundSeconds());
        nivel.setRoundHearts(datos.roundHearts());
        nivel.setMinSeconds(datos.minSeconds());
        nivel.setGoalScore(datos.goalScore());
        nivel.setMaxScore(datos.maxScore());
        nivel.setMaxScorePerSecond(datos.maxScorePerSecond());
        nivel.setRewardTc(datos.rewardTc());
        nivel.setWinsToLevelUp(datos.winsToLevelUp());
        nivel.setBonusProductId(datos.bonusProductId());
        nivel.setBonusQuantity(datos.bonusQuantity());
        nivel.setBonusMaxPerWeek(datos.bonusMaxPerWeek());
        nivel.setDifficulty(datos.difficulty().toString());
    }
}
