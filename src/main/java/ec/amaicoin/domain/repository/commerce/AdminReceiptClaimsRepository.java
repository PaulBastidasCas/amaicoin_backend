package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.enums.ReceiptClaimStatus;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.commerce.AdminReceiptClaimsView;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface AdminReceiptClaimsRepository extends ReadOnlyRepository<AdminReceiptClaimsView, UUID> {

    Slice<AdminReceiptClaimsView> findByStatusOrderByCreatedAt(ReceiptClaimStatus status, Pageable page);

    Slice<AdminReceiptClaimsView> findByStatusNotOrderByResolvedAtDesc(ReceiptClaimStatus status, Pageable page);
}
