package ec.amaicoin.gamification.roulette.api;

import ec.amaicoin.gamification.roulette.application.PrizeData;
import ec.amaicoin.gamification.roulette.application.PrizeDetail;
import ec.amaicoin.gamification.roulette.application.RouletteService;
import ec.amaicoin.web.support.PageResponse;
import jakarta.validation.Valid;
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
@RequestMapping("/api/admin/roulette-prizes")
public class RoulettePrizeAdminController {

    private final RouletteService ruleta;

    public RoulettePrizeAdminController(RouletteService ruleta) {
        this.ruleta = ruleta;
    }

    @GetMapping
    public PageResponse<PrizeDetail> list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ruleta.prizes(PageResponse.request(page, size));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PrizeDetail create(@Valid @RequestBody PrizeData datos) {
        return ruleta.create(datos);
    }

    @PutMapping("/{id}")
    public PrizeDetail update(@PathVariable UUID id, @Valid @RequestBody PrizeData datos) {
        return ruleta.update(id, datos);
    }
}
