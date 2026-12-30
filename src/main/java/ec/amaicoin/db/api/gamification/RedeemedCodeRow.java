package ec.amaicoin.db.api.gamification;

import java.math.BigDecimal;
import java.util.UUID;

/** Lo que entregó un código físico: un producto digital o TiendaCoin. Resultado de {@code fn_redeem_code}. */
public record RedeemedCodeRow(String code, UUID productId, String productName, int quantity, BigDecimal storeCoin) {
}
