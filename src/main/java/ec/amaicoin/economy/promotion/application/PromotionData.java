package ec.amaicoin.economy.promotion.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;

/**
 * Lo que escribe el administrador de una promoción.
 *
 * @param membersOnly solo para quien tiene el Pase
 * @param version la que tenía al abrirla; si otro la cambió mientras tanto, responde 409
 */
public record PromotionData(
        @NotNull @Pattern(regexp = "[A-Z0-9_-]{3,40}", message = "usa de 3 a 40 mayúsculas, números o guiones") String code,
        @NotBlank @Size(max = 120) String name,
        @Size(max = 2000) String description,
        @Size(max = 500) @Pattern(regexp = "https://\\S+", message = "debe ser una dirección https") String imageUrl,
        @NotNull OffsetDateTime startsAt,
        @NotNull OffsetDateTime endsAt,
        @NotNull Boolean membersOnly,
        @NotNull Boolean active,
        Long version) {
}
