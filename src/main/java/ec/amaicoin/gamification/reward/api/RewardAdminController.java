package ec.amaicoin.gamification.reward.api;

import ec.amaicoin.gamification.reward.application.RewardGrant;
import ec.amaicoin.gamification.reward.application.RewardService;
import ec.amaicoin.gamification.reward.infrastructure.PhysicalReward;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/rewards")
public class RewardAdminController {

    public record RewardGranted(boolean granted) {
    }

    public record RewardExtension(@NotNull @Min(1) @Max(90) Integer days, @NotBlank @Size(max = 200) String note) {
    }

    private final RewardService premios;

    public RewardAdminController(RewardService premios) {
        this.premios = premios;
    }

    @GetMapping
    public List<PhysicalReward> list(@RequestParam UUID userId) {
        return premios.list(userId);
    }

    @PostMapping
    public RewardGranted grant(@Valid @RequestBody RewardGrant datos) {
        return new RewardGranted(premios.grant(datos));
    }

    @PostMapping("/{id}/extend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void extend(@PathVariable UUID id, @Valid @RequestBody RewardExtension datos) {
        premios.extend(id, datos.days(), datos.note());
    }
}
