package ec.amaicoin.commerce.cash.application;

import ec.amaicoin.commerce.cash.infrastructure.CartTurn;
import ec.amaicoin.commerce.cash.infrastructure.CartTurnReader;
import ec.amaicoin.db.api.commerce.CommerceDb;
import ec.amaicoin.db.api.commerce.ProductToCountRow;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.repository.commerce.CashSessionsRepository;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.PageResponse;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** La caja de cada turno (RF-TUR-02). La base suma lo cobrado y no deja reabrirla. */
@Service
@DbRetry
@Transactional
public class CashSessionService {

    private final CommerceDb db;
    private final CashSessionsRepository cajas;
    private final CartTurnReader turnos;

    public CashSessionService(CommerceDb db, CashSessionsRepository cajas, CartTurnReader turnos) {
        this.db = db;
        this.cajas = cajas;
        this.turnos = turnos;
    }

    @Transactional(readOnly = true)
    public List<CartTurn> todayTurns() {
        return turnos.findToday();
    }

    /** Las de sus carritos, o todas si es un administrador. */
    @Transactional(readOnly = true)
    public PageResponse<CashSessionSummary> list(Pageable pagina) {
        return PageResponse.of(cajas.findAllByOrderByBusinessDateDescStartTimeDesc(pagina), CashSessionSummary::of);
    }

    @Transactional(readOnly = true)
    public CashSessionSummary get(UUID id) {
        return leer(id);
    }

    @Transactional(readOnly = true)
    public List<ProductToCountRow> productsToCount(UUID id) {
        return db.productsToCount(id);
    }

    public CashSessionSummary open(UUID scheduleId, BigDecimal montoInicial) {
        return leer(db.openCashSession(scheduleId, montoInicial));
    }

    /**
     * @param contado el efectivo que hay en la caja
     * @param productos cuántas unidades hay de cada producto. Una diferencia no impide cerrar: la ve el administrador en su reporte
     * @param nota obligatoria si el efectivo no cuadra
     */
    public CashSessionSummary close(UUID id, BigDecimal contado, List<CountedProduct> productos, String nota) {
        db.closeCashSession(id, contado, CountedProduct.toJson(productos), nota);
        return leer(id);
    }

    private CashSessionSummary leer(UUID id) {
        return cajas.findById(id).map(CashSessionSummary::of).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "CASH_SESSION_NOT_FOUND", "No encontramos esa caja"));
    }
}
