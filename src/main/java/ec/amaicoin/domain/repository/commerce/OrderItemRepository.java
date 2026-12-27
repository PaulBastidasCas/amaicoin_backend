package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.entity.commerce.OrderItem;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;

public interface OrderItemRepository extends ReadOnlyRepository<OrderItem, UUID> {
}
