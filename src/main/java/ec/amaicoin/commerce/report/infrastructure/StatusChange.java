package ec.amaicoin.commerce.report.infrastructure;

import ec.amaicoin.domain.enums.OrderStatus;
import java.time.OffsetDateTime;

/** Un cambio de estado de un pedido. Sin {@code changedByName}, lo hizo el sistema o un invitado. */
public record StatusChange(OrderStatus fromStatus, OrderStatus toStatus, String changedByName,
        OffsetDateTime changedAt) {
}
