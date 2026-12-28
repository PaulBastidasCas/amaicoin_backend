package ec.amaicoin.commerce.inventory.application;

import ec.amaicoin.domain.enums.InventoryReason;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Un movimiento de stock. {@code delta} suma en una reposición (RESTOCK), resta en una merma (SHRINKAGE) y va en
 * cualquier sentido en un ajuste (ADJUSTMENT). Repetir {@code requestKey} no lo aplica dos veces.
 */
public record StockChange(@NotNull UUID cartId, @NotNull UUID productId, @NotNull Integer delta,
        @NotNull InventoryReason reason, @NotBlank @Size(max = 200) String note,
        @NotNull @Pattern(regexp = "[A-Za-z0-9_.:-]{8,50}") String requestKey) {
}
