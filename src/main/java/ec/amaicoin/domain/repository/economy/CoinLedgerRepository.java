package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.entity.economy.CoinLedgerEntry;
import ec.amaicoin.domain.repository.ReadOnlyRepository;

public interface CoinLedgerRepository extends ReadOnlyRepository<CoinLedgerEntry, Long> {
}
