package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.commerce.AdminOrdersAuditView;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface AdminOrdersAuditRepository extends ReadOnlyRepository<AdminOrdersAuditView, UUID> {

    Slice<AdminOrdersAuditView> findByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDescOrderIdDesc(
            OffsetDateTime from, OffsetDateTime until, Pageable page);
}
