package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.entity.commerce.Cart;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface CartRepository extends ReadOnlyRepository<Cart, UUID>, SavingRepository<Cart> {

    Slice<Cart> findAllByOrderByName(Pageable page);
}
