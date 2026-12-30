package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.commerce.AdminStockCountsView;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Query;

public interface AdminStockCountsRepository extends ReadOnlyRepository<AdminStockCountsView, UUID> {

    /** Solo lo que no cuadró, de lo último a lo primero. */
    @Query("""
            select v from AdminStockCountsView v
             where v.difference <> 0 and v.countedAt >= :from and v.countedAt < :until
             order by v.countedAt desc, v.productName, v.countId""")
    Slice<AdminStockCountsView> findDifferences(OffsetDateTime from, OffsetDateTime until, Pageable page);
}
