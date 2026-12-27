package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.economy.UserCoinHistoryView;

public interface UserCoinHistoryRepository extends ReadOnlyRepository<UserCoinHistoryView, Long> {
}
