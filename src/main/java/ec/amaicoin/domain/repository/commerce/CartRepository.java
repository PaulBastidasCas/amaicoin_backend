package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.entity.commerce.Cart;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.UUID;

public interface CartRepository extends ReadOnlyRepository<Cart, UUID>, SavingRepository<Cart> {
}
