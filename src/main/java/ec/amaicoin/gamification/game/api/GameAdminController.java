package ec.amaicoin.gamification.game.api;

import ec.amaicoin.gamification.game.application.GameAdminService;
import ec.amaicoin.gamification.game.application.GameData;
import ec.amaicoin.gamification.game.application.GameDetail;
import ec.amaicoin.gamification.game.application.LevelData;
import ec.amaicoin.gamification.game.infrastructure.GameUsage;
import ec.amaicoin.gamification.game.infrastructure.PlayerToReview;
import ec.amaicoin.gamification.game.infrastructure.SessionToReview;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/games")
public class GameAdminController {

    private static final int MAX_DIAS = 366;

    /** Uno, dos o los tres niveles. */
    public record Levels(@NotEmpty @Size(max = 3) List<@NotNull @Valid LevelData> levels) {
    }

    public record Reason(@NotBlank @Size(max = 200) String note) {
    }

    private final GameAdminService juegos;

    public GameAdminController(GameAdminService juegos) {
        this.juegos = juegos;
    }

    @GetMapping
    public List<GameDetail> list() {
        return juegos.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GameDetail create(@Valid @RequestBody GameData datos) {
        return juegos.create(datos);
    }

    @PutMapping("/{code}")
    public GameDetail update(@PathVariable String code, @Valid @RequestBody GameData datos) {
        return juegos.update(code, datos);
    }

    @PutMapping("/{code}/levels")
    public GameDetail updateLevels(@PathVariable String code, @Valid @RequestBody Levels datos) {
        return juegos.updateLevels(code, datos.levels());
    }

    /** De los últimos días, igual que los otros dos reportes. Fuera de rango usa el valor permitido más cercano. */
    @GetMapping("/reports/usage")
    public List<GameUsage> usage(@RequestParam(defaultValue = "30") int days) {
        return juegos.usage(Math.clamp(days, 1, MAX_DIAS));
    }

    @GetMapping("/reports/sessions")
    public List<SessionToReview> sessionsToReview(@RequestParam(defaultValue = "7") int days) {
        return juegos.sessionsToReview(Math.clamp(days, 1, MAX_DIAS));
    }

    @GetMapping("/reports/players")
    public List<PlayerToReview> playersToReview(@RequestParam(defaultValue = "30") int days) {
        return juegos.playersToReview(Math.clamp(days, 1, MAX_DIAS));
    }

    @PostMapping("/sessions/{id}/void")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void voidSession(@PathVariable UUID id, @Valid @RequestBody Reason datos) {
        juegos.voidSession(id, datos.note());
    }

    @PostMapping("/{code}/players/{userId}/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPlayer(@PathVariable String code, @PathVariable UUID userId, @Valid @RequestBody Reason datos) {
        juegos.resetPlayer(code, userId, datos.note());
    }
}
