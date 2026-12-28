package ec.amaicoin.commerce.order.api;

import ec.amaicoin.commerce.order.application.CheckoutService;
import ec.amaicoin.commerce.order.application.NewOrder;
import ec.amaicoin.commerce.order.application.OrderDetail;
import ec.amaicoin.commerce.order.application.OrderLine;
import ec.amaicoin.commerce.order.application.OrderService;
import ec.amaicoin.files.ImageFile;
import ec.amaicoin.web.ratelimit.UserRateLimiter;
import ec.amaicoin.web.support.CurrentSession;
import ec.amaicoin.web.support.PageResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/student/orders")
public class OrderController {

    private final CheckoutService caja;
    private final OrderService pedidos;
    private final UserRateLimiter limite;

    public OrderController(CheckoutService caja, OrderService pedidos, UserRateLimiter limite) {
        this.caja = caja;
        this.pedidos = pedidos;
        this.limite = limite;
    }

    /** En efectivo o con TiendaCoin. */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public OrderDetail create(@Valid @RequestBody NewOrder datos, JwtAuthenticationToken sesion) {
        return caja.student(usuario(sesion), datos, null);
    }

    /** Con DeUna: la parte «order» lleva el pedido en JSON, y «receipt», la captura. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public OrderDetail createWithReceipt(@Valid @RequestPart("order") NewOrder datos,
            @RequestPart("receipt") MultipartFile captura, JwtAuthenticationToken sesion) {
        limite.check(usuario(sesion), UserRateLimiter.Use.SEND_RECEIPT);
        return caja.student(usuario(sesion), datos, ImageFile.of(captura));
    }

    @GetMapping
    public PageResponse<OrderDetail> list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size, JwtAuthenticationToken sesion) {
        return pedidos.list(usuario(sesion), PageResponse.request(page, size));
    }

    @GetMapping("/{id}")
    public OrderDetail get(@PathVariable UUID id, JwtAuthenticationToken sesion) {
        return pedidos.get(usuario(sesion), id);
    }

    @PostMapping("/{id}/items")
    public OrderDetail addItem(@PathVariable UUID id, @Valid @RequestBody OrderLine linea, JwtAuthenticationToken sesion) {
        return pedidos.addItem(usuario(sesion), id, linea);
    }

    @DeleteMapping("/{id}/items/{itemId}")
    public OrderDetail removeItem(@PathVariable UUID id, @PathVariable UUID itemId, JwtAuthenticationToken sesion) {
        return pedidos.removeItem(usuario(sesion), id, itemId);
    }

    @PostMapping("/{id}/cancel")
    public OrderDetail cancel(@PathVariable UUID id, JwtAuthenticationToken sesion) {
        return pedidos.cancel(usuario(sesion), id);
    }

    private static UUID usuario(JwtAuthenticationToken sesion) {
        return CurrentSession.of(sesion).userId();
    }
}
