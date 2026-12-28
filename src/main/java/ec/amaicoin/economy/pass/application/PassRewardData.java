package ec.amaicoin.economy.pass.application;

import ec.amaicoin.domain.entity.economy.PassReward;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.UUID;

/** El premio de un nivel: un producto, TiendaCoin o ambos. El premio comprado no da TiendaCoin. */
public record PassRewardData(UUID productId, @NotNull @Min(1) @Max(20) Integer quantity,
        @Positive @Digits(integer = 1, fraction = 6) BigDecimal storeCoin) {

    static PassRewardData of(PassReward p) {
        return new PassRewardData(p.getProductId(), p.getQuantity(), p.getStoreCoin());
    }
}
