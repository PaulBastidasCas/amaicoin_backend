package ec.amaicoin.gamification.game.api;

import ec.amaicoin.domain.enums.GameDifficulty;
import ec.amaicoin.gamification.game.application.GameInfo;
import ec.amaicoin.gamification.game.application.GameResult;
import ec.amaicoin.gamification.game.application.GameService;
import ec.amaicoin.gamification.game.application.RunningGame;
import ec.amaicoin.web.support.CurrentSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/student/games")
public class GameController {

    /** Sin nivel, se juega el más alto que tiene abierto. */
    public record Start(GameDifficulty level) {
    }

    /** {@code heartsLeft}: con cuántos corazones terminó la ronda. {@code details}: lo propio del juego. */
    public record Finish(@NotNull Boolean won, @NotNull @PositiveOrZero Integer score, @PositiveOrZero Integer heartsLeft,
            JsonNode details) {
    }

    private final GameService juegos;

    public GameController(GameService juegos) {
        this.juegos = juegos;
    }

    @GetMapping
    public List<GameInfo> list(JwtAuthenticationToken sesion) {
        return juegos.list(CurrentSession.of(sesion).userId());
    }

    /** Responde 204 si no hay una partida en curso. */
    @GetMapping("/sessions/current")
    public ResponseEntity<RunningGame> current(JwtAuthenticationToken sesion) {
        return juegos.current(CurrentSession.of(sesion).userId()).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/{code}/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    public RunningGame start(@PathVariable String code, @Valid @RequestBody Start datos, JwtAuthenticationToken sesion) {
        return juegos.start(CurrentSession.of(sesion).userId(), code, datos.level());
    }

    @PostMapping("/sessions/{id}/finish")
    public GameResult finish(@PathVariable UUID id, @Valid @RequestBody Finish datos, JwtAuthenticationToken sesion) {
        String detalle = datos.details() == null || datos.details().isNull() ? null : datos.details().toString();
        return juegos.finish(CurrentSession.of(sesion).userId(), id, datos.won(), datos.score(), datos.heartsLeft(),
                detalle);
    }

    @PostMapping("/sessions/{id}/abandon")
    public GameResult abandon(@PathVariable UUID id, JwtAuthenticationToken sesion) {
        return juegos.abandon(CurrentSession.of(sesion).userId(), id);
    }
}
