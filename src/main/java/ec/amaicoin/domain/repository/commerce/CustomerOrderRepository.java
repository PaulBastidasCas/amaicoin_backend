package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.entity.commerce.CustomerOrder;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.commerce.PlacedOrder;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Query;

public interface CustomerOrderRepository extends ReadOnlyRepository<CustomerOrder, UUID> {

    /** Los pedidos de un cliente, del más nuevo al más antiguo. */
    @Query("""
            select new ec.amaicoin.domain.view.commerce.PlacedOrder(
                   o, l.name, c.name, s.slotName, s.startTime, s.endTime)
              from CustomerOrder o
              left join Schedule s on s.id = o.scheduleId
              left join Location l on l.id = o.locationId
              left join Cart c on c.id = o.cartId
             where o.userId = :userId
             order by o.createdAt desc, o.id desc""")
    Slice<PlacedOrder> findPlaced(UUID userId, Pageable page);

    /** Vacío si no es suyo. */
    @Query("""
            select new ec.amaicoin.domain.view.commerce.PlacedOrder(
                   o, l.name, c.name, s.slotName, s.startTime, s.endTime)
              from CustomerOrder o
              left join Schedule s on s.id = o.scheduleId
              left join Location l on l.id = o.locationId
              left join Cart c on c.id = o.cartId
             where o.userId = :userId and o.id = :orderId""")
    Optional<PlacedOrder> findPlaced(UUID userId, UUID orderId);
}
