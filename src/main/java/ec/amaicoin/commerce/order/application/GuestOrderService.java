package ec.amaicoin.commerce.order.application;

import ec.amaicoin.db.api.DbApi;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.web.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Los pedidos sin cuenta (RF-PED-02): solo físicos, solo por DeUna y sin guardar ningún dato personal. */
@Service
@DbRetry
@Transactional
public class GuestOrderService {

    private final DbApi db;

    public GuestOrderService(DbApi db) {
        this.db = db;
    }

    /** Queda apartado hasta {@code receiptDueAt}. La base rechaza una clave corta y los pedidos sin cuenta si están apagados. */
    public GuestOrder create(NewOrder nuevo) {
        return get(db.createOrder(nuevo.paymentMethod(), OrderLine.toJson(nuevo.items()), nuevo.requestKey(),
                nuevo.scheduleId(), nuevo.serviceDate()).qrToken());
    }

    @Transactional(readOnly = true)
    public GuestOrder get(String qrToken) {
        return db.guestOrder(qrToken).map(pedido -> new GuestOrder(qrToken, pedido)).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "No encontramos ese pedido"));
    }
}
