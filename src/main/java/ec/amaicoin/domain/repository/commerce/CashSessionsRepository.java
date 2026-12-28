package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.commerce.CashSessionsView;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface CashSessionsRepository extends ReadOnlyRepository<CashSessionsView, UUID> {

    Slice<CashSessionsView> findAllByOrderByBusinessDateDescStartTimeDesc(Pageable page);
}
