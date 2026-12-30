package ec.amaicoin.commerce.cash.application;

import ec.amaicoin.commerce.cash.infrastructure.DirectSaleReader;
import ec.amaicoin.commerce.cash.infrastructure.DirectSaleRow;
import ec.amaicoin.commerce.cash.infrastructure.SellableProduct;
import ec.amaicoin.db.api.commerce.CommerceDb;
import ec.amaicoin.db.error.DbRetry;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lo que se vende en el carrito sin la app: baja el stock y suma a la caja abierta. */
@Service
@DbRetry
@Transactional
public class DirectSaleService {

    private final CommerceDb db;
    private final DirectSaleReader ventas;

    public DirectSaleService(CommerceDb db, DirectSaleReader ventas) {
        this.db = db;
        this.ventas = ventas;
    }

    @Transactional(readOnly = true)
    public List<SellableProduct> sellable(UUID sessionId) {
        return ventas.findSellable(sessionId);
    }

    @Transactional(readOnly = true)
    public List<DirectSaleRow> list(UUID sessionId) {
        return ventas.findBySession(sessionId);
    }

    /** Repetir la misma clave devuelve la misma venta. */
    public List<DirectSaleRow> register(UUID sessionId, List<SaleLine> lineas, String requestKey) {
        db.registerDirectSale(sessionId, SaleLine.toJson(lineas), requestKey);
        return ventas.findByRequest(sessionId, requestKey);
    }

    /** Devuelve el producto al stock. Solo mientras la caja sigue abierta. */
    public void voidSale(UUID saleId, String nota) {
        db.voidDirectSale(saleId, nota);
    }
}
