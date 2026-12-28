package ec.amaicoin.commerce.order.application;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.math.BigDecimal;
import java.util.List;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Una línea por pedir: un producto, un producto en promoción o un premio ganado. Lleva el precio que vio el cliente, en
 * dólares o en TiendaCoin según cómo paga, para que la base rechace el pedido si ya cambió.
 */
public record OrderLine(UUID productId, UUID promotionId, UUID rewardId, @Min(1) @Max(50) Integer quantity,
        @Digits(integer = 8, fraction = 2) BigDecimal unitPrice, @Digits(integer = 12, fraction = 6) BigDecimal unitCoins) {

    /** Como lo espera fn_create_order. Son solo identificadores y números: no hay texto que escapar. */
    String toJson() {
        StringJoiner json = new StringJoiner(",", "{", "}");
        agregar(json, "product_id", texto(productId));
        agregar(json, "promotion_id", texto(promotionId));
        agregar(json, "reward_id", texto(rewardId));
        agregar(json, "quantity", quantity == null ? null : quantity.toString());
        agregar(json, "unit_price", unitPrice == null ? null : unitPrice.toPlainString());
        agregar(json, "unit_coins", unitCoins == null ? null : unitCoins.toPlainString());
        return json.toString();
    }

    static String toJson(List<OrderLine> lineas) {
        return lineas.stream().map(OrderLine::toJson).collect(Collectors.joining(",", "[", "]"));
    }

    private static String texto(UUID id) {
        return id == null ? null : '"' + id.toString() + '"';
    }

    private static void agregar(StringJoiner json, String campo, String valor) {
        if (valor != null) {
            json.add('"' + campo + "\":" + valor);
        }
    }
}
