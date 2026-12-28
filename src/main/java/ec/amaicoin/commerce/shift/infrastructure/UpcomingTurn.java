package ec.amaicoin.commerce.shift.infrastructure;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Un turno al que todavía se puede pedir: una franja en una fecha. {@code startsAt} sirve para pedir su catálogo. */
public record UpcomingTurn(UUID scheduleId, String slotName, LocalDate serviceDate, LocalTime startTime,
        LocalTime endTime, OffsetDateTime startsAt, UUID cartId, String cartName) {
}
