package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.commerce.AdminPendingVerificationsView;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface AdminPendingVerificationsRepository extends ReadOnlyRepository<AdminPendingVerificationsView, UUID> {

    Slice<AdminPendingVerificationsView> findAllByOrderByReceiptSentAt(Pageable page);
}
