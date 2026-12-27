package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.entity.commerce.CustomerOrder;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;

public interface CustomerOrderRepository extends ReadOnlyRepository<CustomerOrder, UUID> {
}
