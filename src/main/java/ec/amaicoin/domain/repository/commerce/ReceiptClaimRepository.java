package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.entity.commerce.ReceiptClaim;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;

public interface ReceiptClaimRepository extends ReadOnlyRepository<ReceiptClaim, UUID> {
}
