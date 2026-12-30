package ec.amaicoin.commerce.cash.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/** Cuántas unidades de un producto contó en el carrito quien cierra la caja. */
public record CountedProduct(@NotNull UUID productId, @NotNull @Min(0) @Max(9999) Integer units) {

    /** Como lo espera fn_close_cash_session. */
    static String toJson(List<CountedProduct> contados) {
        return contados.stream()
                .map(contado -> "{\"product_id\":\"%s\",\"units\":%d}".formatted(contado.productId(), contado.units()))
                .collect(Collectors.joining(",", "[", "]"));
    }
}
