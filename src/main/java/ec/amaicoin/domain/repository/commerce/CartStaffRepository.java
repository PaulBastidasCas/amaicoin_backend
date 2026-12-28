package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.entity.commerce.CartStaff;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.Optional;
import java.util.UUID;

public interface CartStaffRepository extends ReadOnlyRepository<CartStaff, UUID>, SavingRepository<CartStaff> {

    Optional<CartStaff> findByCartIdAndUserId(UUID cartId, UUID userId);

    void delete(CartStaff cartStaff);
}
