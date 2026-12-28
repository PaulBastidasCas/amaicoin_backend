package ec.amaicoin.gamification.code.application;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Un lote de códigos iguales. Cada uno da {@code quantity} unidades de un producto digital o {@code storeCoin}, no los dos.
 * Con {@code maxRedemptions} mayor que 1 es una campaña: un mismo código sirve para varios estudiantes, una vez cada uno.
 */
public record CodeBatch(UUID productId, @Positive @Digits(integer = 6, fraction = 6) BigDecimal storeCoin,
        @NotNull @Min(1) @Max(5000) Integer count, @NotNull @Positive Integer quantity,
        @NotNull @Positive Integer maxRedemptions, OffsetDateTime expiresAt,
        @NotNull @Pattern(regexp = "[A-Za-z0-9]{1,12}", message = "usa de 1 a 12 letras o números") String prefix) {
}
