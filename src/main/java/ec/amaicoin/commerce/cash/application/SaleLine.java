package ec.amaicoin.commerce.cash.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/** Un producto de una venta directa. El precio lo pone el catálogo. */
public record SaleLine(@NotNull UUID productId, @NotNull @Min(1) @Max(100) Integer quantity) {

    /** Como lo espera fn_register_direct_sale. */
    static String toJson(List<SaleLine> lineas) {
        return lineas.stream()
                .map(linea -> "{\"product_id\":\"%s\",\"quantity\":%d}".formatted(linea.productId(), linea.quantity()))
                .collect(Collectors.joining(",", "[", "]"));
    }
}
