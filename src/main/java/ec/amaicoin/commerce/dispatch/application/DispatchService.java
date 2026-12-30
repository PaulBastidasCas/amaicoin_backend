package ec.amaicoin.commerce.dispatch.application;

import ec.amaicoin.db.api.DbApi;
import ec.amaicoin.db.api.OrderTicketRow;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.enums.CancelReason;
import ec.amaicoin.domain.repository.commerce.VendorActiveOrdersRepository;
import ec.amaicoin.web.support.PageResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El panel del vendedor (RF-DSP-01). Qué pedidos ve y cuáles puede entregar lo decide la base, según sus carritos. Al
 * entregar, ella también acredita puntos, corazones y monedas.
 */
@Service
@DbRetry
@Transactional
public class DispatchService {

    private final DbApi db;
    private final VendorActiveOrdersRepository pedidos;

    public DispatchService(DbApi db, VendorActiveOrdersRepository pedidos) {
        this.db = db;
        this.pedidos = pedidos;
    }

    @Transactional(readOnly = true)
    public PageResponse<VendorOrder> pending(Pageable pagina) {
        return PageResponse.of(pedidos.findAllByOrderByServiceDateAscStartTimeAscCreatedAtAsc(pagina), VendorOrder::of);
    }

    /** Por el QR o el código secreto del cliente, o por su cédula completa. */
    @Transactional(readOnly = true)
    public List<VendorOrder> find(String codigo, String cedula) {
        List<UUID> encontrados = db.vendorFindOrders(codigo, cedula);
        return encontrados.isEmpty() ? List.of()
                : pedidos.findByOrderIdInOrderByStartTimeAscCreatedAtAsc(encontrados).stream().map(VendorOrder::of).toList();
    }

    /**
     * @param codigo el que muestra el cliente en su teléfono. Un vendedor siempre lo necesita, también si cobra en efectivo
     * @param cartId el carrito que entrega; sin él, la base elige el que está en turno
     */
    public OrderTicketRow dispatch(UUID orderId, String codigo, UUID cartId) {
        return db.dispatchOrder(orderId, codigo, cartId);
    }

    /** Solo un administrador: a un vendedor, la base le responde AP010. */
    public OrderTicketRow cancel(UUID orderId, CancelReason motivo) {
        return db.cancelOrder(orderId, motivo);
    }
}
