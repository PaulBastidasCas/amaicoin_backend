package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.view.economy.LedgerMismatchRow;
import ec.amaicoin.domain.view.economy.LedgerMismatchesView;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface LedgerMismatchesRepository extends Repository<LedgerMismatchesView, String> {

    @Query("""
            select new ec.amaicoin.domain.view.economy.LedgerMismatchRow(
                   v.cache, v.key, v.cached, v.fromLedger)
              from LedgerMismatchesView v
             order by v.cache, v.key""")
    List<LedgerMismatchRow> findMismatches();
}
