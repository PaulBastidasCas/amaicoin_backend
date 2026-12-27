package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.economy.UserWalletView;
import java.util.UUID;

public interface UserWalletRepository extends ReadOnlyRepository<UserWalletView, UUID> {
}
