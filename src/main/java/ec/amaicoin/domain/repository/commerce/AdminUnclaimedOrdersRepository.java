package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.commerce.AdminUnclaimedOrdersView;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface AdminUnclaimedOrdersRepository extends ReadOnlyRepository<AdminUnclaimedOrdersView, UUID> {

    Slice<AdminUnclaimedOrdersView> findAllByOrderByPickupUntil(Pageable page);
}
