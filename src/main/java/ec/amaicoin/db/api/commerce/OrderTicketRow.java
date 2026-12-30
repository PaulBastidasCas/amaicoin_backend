package ec.amaicoin.db.api.commerce;

import ec.amaicoin.domain.enums.OrderStatus;
import ec.amaicoin.domain.enums.PaymentMethod;
import java.math.BigDecimal;
import java.util.UUID;

/** Cómo quedó un pedido, sin datos del cliente. Es el tipo {@code order_ticket} de la base. */
public record OrderTicketRow(UUID orderId, String orderCode, OrderStatus status, BigDecimal totalAmount,
        BigDecimal totalCoins, PaymentMethod paymentMethod) {
}
