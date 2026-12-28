package ec.amaicoin.commerce.cash.infrastructure;

import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Un turno de hoy. Sin {@code cashSessionId}, su caja no se ha abierto. */
public record CartTurn(UUID scheduleId, String slotName, LocalTime startTime, LocalTime endTime, UUID cartId,
        String cartName, String locationName, UUID cashSessionId, OffsetDateTime cashClosedAt) {
}
