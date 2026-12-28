package ec.amaicoin.economy.pass.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Un nivel completo. Se pasa cumpliendo {@code missionsRequired} de sus misiones, y las de juego deben bastar. Las misiones
 * que no vengan en la lista se borran, y su orden es el de la lista. {@code premium} es el premio de quien compró el Pase.
 */
public record PassLevelData(@NotNull @Min(1) @Max(5) Integer missionsRequired,
        @NotNull @Size(max = 10) List<@NotNull @Valid PassMissionData> missions, @Valid PassRewardData free,
        @Valid PassRewardData premium) {
}
