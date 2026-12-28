package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.entity.commerce.InventoryMovement;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface InventoryMovementRepository extends ReadOnlyRepository<InventoryMovement, Long> {

    Slice<InventoryMovement> findByCartIdOrderByIdDesc(UUID cartId, Pageable page);

    Slice<InventoryMovement> findByCartIdAndProductIdOrderByIdDesc(UUID cartId, UUID productId, Pageable page);
}
