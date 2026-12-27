package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.commerce.AdminReceiptClaimsView;
import java.util.UUID;

public interface AdminReceiptClaimsRepository extends ReadOnlyRepository<AdminReceiptClaimsView, UUID> {
}
