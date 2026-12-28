package ec.amaicoin.domain.view.commerce;

import ec.amaicoin.domain.entity.commerce.CustomerOrder;
import java.time.LocalTime;

/** Un pedido con el lugar y el turno de retiro. Si es solo digital, el lugar y el turno vienen vacíos. */
public record PlacedOrder(CustomerOrder order, String locationName, String cartName, String slotName,
        LocalTime startTime, LocalTime endTime) {
}
