package ec.amaicoin.commerce.order.application;

import ec.amaicoin.db.api.DbApi;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.commerce.OrderItem;
import ec.amaicoin.domain.enums.PaymentMethod;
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
 * Los pedidos del estudiante. La base crea el pedido entero en una llamada: precios, stock, topes y cobro. Después de
 * cada cambio se vuelve a leer, porque los triggers completan estados y plazos.
 */
@Service
@DbRetry
@Transactional
public class OrderService {

    private final DbApi db;
    private final CustomerOrderRepository pedidos;
    private final OrderItemRepository lineas;

    public OrderService(DbApi db, CustomerOrderRepository pedidos, OrderItemRepository lineas) {
        this.db = db;
        this.pedidos = pedidos;
        this.lineas = lineas;
    }

    public OrderDetail create(UUID userId, NewOrder nuevo) {
        if (nuevo.paymentMethod() == PaymentMethod.DEUNA) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "RECEIPT_REQUIRED",
                    "Para pagar con DeUna adjunta la captura de la transferencia");
        }
        UUID id = db.createOrder(nuevo.paymentMethod(), OrderLine.toJson(nuevo.items()), nuevo.requestKey(),
                nuevo.scheduleId(), nuevo.serviceDate());
        return leer(userId, id);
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
    public OrderDetail get(UUID userId, UUID orderId) {
        return leer(userId, orderId);
    }

    public OrderDetail addItem(UUID userId, UUID orderId, OrderLine linea) {
        db.addOrderItem(orderId, linea.toJson());
        return leer(userId, orderId);
    }

    public OrderDetail removeItem(UUID userId, UUID orderId, UUID itemId) {
        if (!lineas.existsByIdAndOrderId(itemId, orderId)) {
            throw noExiste();
        }
        db.removeOrderItem(itemId);
        return leer(userId, orderId);
    }

    public OrderDetail cancel(UUID userId, UUID orderId) {
        db.cancelOrder(orderId);
        return leer(userId, orderId);
    }

    private OrderDetail leer(UUID userId, UUID orderId) {
        PlacedOrder pedido = pedidos.findPlaced(userId, orderId).orElseThrow(OrderService::noExiste);
        return OrderDetail.of(pedido, lineas.findByOrderIdInOrderByProductName(List.of(orderId)));
    }

    /** También si es de otra persona: no se dice que existe. */
    private static ApiException noExiste() {
        return new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "No encontramos ese pedido");
    }
}
