package ec.amaicoin.domain.view.economy;



/** Una fila de {@link LedgerMismatchesView}. */
public record LedgerMismatchRow(String cache, String key, String cached, String fromLedger) {
}
