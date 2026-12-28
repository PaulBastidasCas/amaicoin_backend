package ec.amaicoin.avatar.wardrobe.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Un espacio del avatar. {@code code} no cambia después. {@code sortOrder} es su lugar en el dibujo: el menor va más atrás.
 * {@code defaultAssetKey} se dibuja cuando no hay nada puesto.
 */
public record SlotData(
        @NotNull @Pattern(regexp = "[A-Z_]{2,20}", message = "usa de 2 a 20 mayúsculas o _") String code,
        @NotBlank @Size(max = 40) String name,
        @NotNull @Min(1) @Max(10) Integer maxItems,
        @Size(max = 80) String defaultAssetKey,
        @NotNull @Min(0) @Max(1000) Integer sortOrder,
        @NotNull Boolean active) {
}
