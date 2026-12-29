package ec.amaicoin.commerce.order.application;

import ec.amaicoin.commerce.payment.application.PreparedPayment;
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

    /** Si el administrador tiene encendidos los pedidos sin cuenta. */
    @Transactional(readOnly = true)
    public boolean enabled() {
        return db.boolSetting("guest_orders_enabled");
    }

    public Placed<GuestOrder> create(NewOrder nuevo, PreparedPayment pago) {
        DbApi.CreatedOrder creado = db.createOrder(nuevo.paymentMethod(), OrderLine.toJson(nuevo.items()),
                nuevo.requestKey(), nuevo.scheduleId(), nuevo.serviceDate(), pago.receiptUrl(), pago.receiptSha256());
        return new Placed<>(get(creado.qrToken()), creado.receiptUrl());
    }

    @Transactional(readOnly = true)
    public GuestOrder get(String qrToken) {
        return db.guestOrder(qrToken).map(pedido -> new GuestOrder(qrToken, pedido)).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "No encontramos ese pedido"));
    }
}
