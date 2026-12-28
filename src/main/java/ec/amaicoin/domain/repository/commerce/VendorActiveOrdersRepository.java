package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.commerce.VendorActiveOrdersView;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface VendorActiveOrdersRepository extends ReadOnlyRepository<VendorActiveOrdersView, UUID> {

    Slice<VendorActiveOrdersView> findAllByOrderByServiceDateAscStartTimeAscCreatedAtAsc(Pageable page);

    List<VendorActiveOrdersView> findByOrderIdInOrderByStartTimeAscCreatedAtAsc(Collection<UUID> orderIds);
}
