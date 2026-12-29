package ec.amaicoin.commerce.order.api;

import ec.amaicoin.commerce.order.application.NewOrder;
import ec.amaicoin.commerce.order.application.OrderDetail;
import ec.amaicoin.commerce.order.application.OrderLine;
import ec.amaicoin.commerce.order.application.OrderService;
import ec.amaicoin.commerce.payment.application.ReceiptUploadService;
import ec.amaicoin.files.ImageFile;
import ec.amaicoin.web.support.CurrentSession;
import ec.amaicoin.web.support.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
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

    /** El número de transacción que muestra DeUna después de transferir. */
    public record ReceiptData(@NotBlank @Size(max = 40) String reference) {
    }

    /** {@code late}: el apartado ya había vencido. El pedido no revive, y un administrador revisa el pago para devolverlo. */
    public record SentReceipt(boolean late, OrderDetail order) {
    }

    private final OrderService pedidos;
    private final ReceiptUploadService capturas;

    public OrderController(OrderService pedidos, ReceiptUploadService capturas) {
        this.pedidos = pedidos;
        this.capturas = capturas;
    }

    /** Con DeUna queda apartado: la PWA muestra a dónde transferir solo después de esta respuesta. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderDetail create(@Valid @RequestBody NewOrder datos, JwtAuthenticationToken sesion) {
        return pedidos.create(usuario(sesion), datos);
    }

    /** La captura de un pedido por DeUna: la parte «data» lleva el número en JSON, y «receipt», la imagen. Se puede repetir. */
    @PostMapping(path = "/{id}/receipt", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SentReceipt sendReceipt(@PathVariable UUID id, @Valid @RequestPart("data") ReceiptData datos,
            @RequestPart("receipt") MultipartFile captura, JwtAuthenticationToken sesion) {
        boolean tarde = capturas.send(id, datos.reference(), ImageFile.of(captura)).late();
        return new SentReceipt(tarde, pedidos.get(usuario(sesion), id));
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
