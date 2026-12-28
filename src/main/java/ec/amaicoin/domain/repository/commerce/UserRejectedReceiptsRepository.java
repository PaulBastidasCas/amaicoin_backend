package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.commerce.UserRejectedReceiptsView;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface UserRejectedReceiptsRepository extends ReadOnlyRepository<UserRejectedReceiptsView, UUID> {

    Slice<UserRejectedReceiptsView> findByUserIdOrderByRejectedAtDesc(UUID userId, Pageable page);
}
