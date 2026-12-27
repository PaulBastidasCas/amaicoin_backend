package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.entity.gamification.WalletLedgerEntry;
import ec.amaicoin.domain.repository.ReadOnlyRepository;

public interface WalletLedgerRepository extends ReadOnlyRepository<WalletLedgerEntry, Long> {
}
