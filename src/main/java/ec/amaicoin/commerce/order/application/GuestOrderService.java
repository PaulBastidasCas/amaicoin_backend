package ec.amaicoin.commerce.order.application;

import ec.amaicoin.db.api.commerce.CommerceDb;
import ec.amaicoin.db.api.commerce.CommerceDb.CreatedGuestOrder;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.web.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Los pedidos sin cuenta (RF-PED-02): solo físicos, solo por DeUna y sin guardar ningún dato personal. Una promoción o un producto
 * especial se muestran, pero al pedirlos la base responde {@code AP022}: se compran con una cuenta.
 */
@Service
@DbRetry
@Transactional
public class GuestOrderService {

    private final CommerceDb db;

    public GuestOrderService(CommerceDb db) {
        this.db = db;
    }

    /** Queda apartado hasta {@code receiptDueAt}. La base rechaza una clave corta y los pedidos sin cuenta si están apagados. */
    public GuestOrder create(NewOrder nuevo) {
        CreatedGuestOrder creado = db.createGuestOrder(nuevo.paymentMethod(), OrderLine.toJson(nuevo.items()),
                nuevo.requestKey(), nuevo.scheduleId(), nuevo.serviceDate());
        return new GuestOrder(creado.qrToken(), creado.order());
    }

    @Transactional(readOnly = true)
    public GuestOrder get(String qrToken) {
        return db.guestOrder(qrToken).map(pedido -> new GuestOrder(qrToken, pedido)).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "No encontramos ese pedido"));
    }
}
