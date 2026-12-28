package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.entity.commerce.CartInventory;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.Optional;
import java.util.UUID;

public interface CartInventoryRepository
        extends ReadOnlyRepository<CartInventory, UUID>, SavingRepository<CartInventory> {

    Optional<CartInventory> findByCartIdAndProductId(UUID cartId, UUID productId);
}
