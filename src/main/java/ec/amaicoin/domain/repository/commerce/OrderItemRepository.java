package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.entity.commerce.OrderItem;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface OrderItemRepository extends ReadOnlyRepository<OrderItem, UUID> {

    List<OrderItem> findByOrderIdInOrderByProductName(Collection<UUID> orderIds);

    boolean existsByIdAndOrderId(UUID id, UUID orderId);
}
