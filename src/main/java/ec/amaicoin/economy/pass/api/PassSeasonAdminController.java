package ec.amaicoin.economy.pass.api;

import ec.amaicoin.economy.pass.application.PassLevelData;
import ec.amaicoin.economy.pass.application.PassSeasonService;
import ec.amaicoin.economy.pass.application.SeasonDetail;
import ec.amaicoin.economy.pass.application.SeasonSummary;
import ec.amaicoin.economy.pass.infrastructure.LevelReach;
import ec.amaicoin.web.error.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/pass-seasons")
public class PassSeasonAdminController {

    private static final int NIVELES = 10;

    /** Sin {@code name}, la base le pone «Temporada» y su número. */
    public record NewSeason(@Size(max = 60) String name) {
    }

    public record SeasonName(@NotBlank @Size(max = 60) String name) {
    }

    /** El último día también cuenta. Sin {@code endsOn} dura lo normal; sin {@code startsOn} vuelve a ser un borrador. */
    public record Schedule(LocalDate startsOn, LocalDate endsOn) {
    }

    public record Gift(@NotNull UUID userId, @NotBlank @Size(max = 200) String note) {
    }

    /** {@code granted} es falso si ya lo tenía. */
    public record PassGranted(boolean granted) {
    }

    private final PassSeasonService temporadas;

    public PassSeasonAdminController(PassSeasonService temporadas) {
        this.temporadas = temporadas;
    }

    @GetMapping
    public List<SeasonSummary> list() {
        return temporadas.list();
    }

    @GetMapping("/{id}")
    public SeasonDetail get(@PathVariable UUID id) {
        return temporadas.get(id);
    }

    @GetMapping("/{id}/progress")
    public List<LevelReach> progress(@PathVariable UUID id) {
        return temporadas.progress(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SeasonDetail create(@Valid @RequestBody NewSeason datos) {
        return temporadas.create(datos.name());
    }

    @PutMapping("/{id}")
    public SeasonDetail rename(@PathVariable UUID id, @Valid @RequestBody SeasonName datos) {
        return temporadas.rename(id, datos.name());
    }

    @PutMapping("/{id}/schedule")
    public SeasonDetail schedule(@PathVariable UUID id, @RequestBody Schedule datos) {
        return temporadas.schedule(id, datos.startsOn(), datos.endsOn());
    }

    @PutMapping("/{id}/levels/{level}")
    public SeasonDetail updateLevel(@PathVariable UUID id, @PathVariable int level,
            @Valid @RequestBody PassLevelData datos) {
        if (level < 1 || level > NIVELES) {
            throw new ApiException(HttpStatus.NOT_FOUND, "LEVEL_NOT_FOUND", "El Pase tiene 10 niveles");
        }
        return temporadas.updateLevel(id, level, datos);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        temporadas.delete(id);
    }

    /** Regala el Pase de la temporada en curso o, entre dos temporadas, el de la siguiente. */
    @PostMapping("/gifts")
    public PassGranted grant(@Valid @RequestBody Gift datos) {
        return new PassGranted(temporadas.grant(datos.userId(), datos.note()));
    }
}
