package ec.amaicoin.commerce.order.application;

import ec.amaicoin.db.api.commerce.CommerceDb;
import ec.amaicoin.db.api.commerce.OrderDetailRow;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.commerce.OrderItem;
import ec.amaicoin.domain.repository.commerce.CustomerOrderRepository;
import ec.amaicoin.domain.repository.commerce.OrderItemRepository;
import ec.amaicoin.domain.view.commerce.PlacedOrder;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.PageResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Los pedidos del estudiante. La base crea el pedido entero en una llamada: precios, stock, topes y cobro. Cada cambio devuelve el
 * pedido como quedó en esa misma llamada, porque los triggers completan estados y plazos: leerlo aparte dejaría el producto bloqueado
 * para los demás durante esos viajes (RNF-REN-01).
 */
@Service
@DbRetry
@Transactional
public class OrderService {

    private final CommerceDb db;
    private final CustomerOrderRepository pedidos;
    private final OrderItemRepository lineas;

    public OrderService(CommerceDb db, CustomerOrderRepository pedidos, OrderItemRepository lineas) {
        this.db = db;
        this.pedidos = pedidos;
        this.lineas = lineas;
    }

    /** Uno por DeUna queda apartado hasta {@code receiptDueAt}: después de crearlo, el estudiante transfiere y envía su captura. */
    public OrderDetail create(NewOrder nuevo) {
        return completo(db.createOrder(nuevo.paymentMethod(), OrderLine.toJson(nuevo.items()), nuevo.requestKey(),
                nuevo.scheduleId(), nuevo.serviceDate()));
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderDetail> list(UUID userId, Pageable pagina) {
        Slice<PlacedOrder> encontrados = pedidos.findPlaced(userId, pagina);
        List<UUID> ids = encontrados.map(pedido -> pedido.order().getId()).getContent();
        Map<UUID, List<OrderItem>> porPedido = lineas.findByOrderIdInOrderByProductName(ids).stream()
                .collect(Collectors.groupingBy(OrderItem::getOrderId));
        return PageResponse.of(encontrados,
                pedido -> OrderDetail.of(pedido, porPedido.getOrDefault(pedido.order().getId(), List.of())));
    }

    @Transactional(readOnly = true)
    public OrderDetail get(UUID orderId) {
        return completo(db.orderDetail(orderId));
    }

    public OrderDetail addItem(UUID orderId, OrderLine linea) {
        return completo(db.addOrderItem(orderId, linea.toJson()));
    }

    public OrderDetail removeItem(UUID orderId, UUID itemId) {
        if (!lineas.existsByIdAndOrderId(itemId, orderId)) {
            throw noExiste();
        }
        return completo(db.removeOrderItem(itemId));
    }

    public OrderDetail cancel(UUID orderId) {
        return completo(db.cancelOrder(orderId));
    }

    private static OrderDetail completo(List<OrderDetailRow> filas) {
        if (filas.isEmpty()) {
            throw noExiste();
        }
        return OrderDetail.of(filas);
    }

    /** También si es de otra persona: no se dice que existe. */
    private static ApiException noExiste() {
        return new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "No encontramos ese pedido");
    }
}
