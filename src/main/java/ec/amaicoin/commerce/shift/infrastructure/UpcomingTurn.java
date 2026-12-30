package ec.amaicoin.commerce.shift.infrastructure;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Un turno que todavía no termina: una franja en una fecha. {@code startsAt} sirve para pedir su catálogo. {@code ordersOpenAt}: desde
 * cuándo se puede pedir para él; antes, la PWA muestra la hora en lugar del botón (RF-PED-01.25).
 * {@code cashPickupUntil} y {@code paidPickupUntil}: hasta cuándo se guardaría un pedido en efectivo y uno ya pagado. La PWA
 * lo muestra antes de confirmar (RF-PAG-02.6 y RF-PAG-03.6).
 */
public record UpcomingTurn(UUID scheduleId, String slotName, LocalDate serviceDate, LocalTime startTime,
        LocalTime endTime, OffsetDateTime startsAt, OffsetDateTime ordersOpenAt, UUID cartId, String cartName,
        OffsetDateTime cashPickupUntil, OffsetDateTime paidPickupUntil) {
}
