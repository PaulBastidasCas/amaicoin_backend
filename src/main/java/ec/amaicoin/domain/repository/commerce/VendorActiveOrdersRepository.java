package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.commerce.VendorActiveOrdersView;
import java.util.UUID;

public interface VendorActiveOrdersRepository extends ReadOnlyRepository<VendorActiveOrdersView, UUID> {
}
