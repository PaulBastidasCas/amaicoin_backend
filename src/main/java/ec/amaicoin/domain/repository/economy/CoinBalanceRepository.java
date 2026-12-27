package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.entity.economy.CoinBalance;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;

public interface CoinBalanceRepository extends ReadOnlyRepository<CoinBalance, UUID> {
}
