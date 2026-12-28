package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.commerce.AdminPendingRefundsView;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface AdminPendingRefundsRepository extends ReadOnlyRepository<AdminPendingRefundsView, UUID> {

    Slice<AdminPendingRefundsView> findAllByOrderByClosedAt(Pageable page);
}
