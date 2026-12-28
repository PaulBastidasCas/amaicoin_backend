package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.economy.UserCoinHistoryView;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface UserCoinHistoryRepository extends ReadOnlyRepository<UserCoinHistoryView, Long> {

    Slice<UserCoinHistoryView> findByUserIdOrderByIdDesc(UUID userId, Pageable page);
}
