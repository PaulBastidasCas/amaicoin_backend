package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.commerce.AdminOrdersAuditView;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Query;

public interface AdminOrdersAuditRepository extends ReadOnlyRepository<AdminOrdersAuditView, UUID> {

    Slice<AdminOrdersAuditView> findByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDescOrderIdDesc(
            OffsetDateTime from, OffsetDateTime until, Pageable page);

    Optional<AdminOrdersAuditView> findByOrderCode(String orderCode);

    /** Los de un estudiante. La vista muestra su nombre, pero no su id. */
    @Query("""
            select v from AdminOrdersAuditView v
             where v.createdAt >= :from and v.createdAt < :until
               and v.orderId in (select o.id from CustomerOrder o where o.userId = :customerId)
             order by v.createdAt desc, v.orderId desc""")
    Slice<AdminOrdersAuditView> findByCustomer(UUID customerId, OffsetDateTime from, OffsetDateTime until, Pageable page);
}
