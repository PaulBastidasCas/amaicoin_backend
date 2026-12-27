package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.commerce.UserRejectedReceiptsView;
import java.util.UUID;

public interface UserRejectedReceiptsRepository extends ReadOnlyRepository<UserRejectedReceiptsView, UUID> {
}
