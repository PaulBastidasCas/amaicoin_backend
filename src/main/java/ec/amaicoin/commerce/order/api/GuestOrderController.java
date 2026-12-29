package ec.amaicoin.commerce.order.api;

import ec.amaicoin.commerce.order.application.CheckoutService;
import ec.amaicoin.commerce.order.application.GuestOrder;
import ec.amaicoin.commerce.order.application.GuestOrderService;
import ec.amaicoin.commerce.order.application.NewOrder;
import ec.amaicoin.commerce.payment.application.ReceiptService;
import ec.amaicoin.files.ImageFile;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/guest/orders")
public class GuestOrderController {

    /** Con el {@code qrToken} se retira el pedido: va en el cuerpo para que no quede en la dirección ni en los registros. */
    public record GuestOrderSearch(@NotBlank @Size(max = 64) String qrToken) {
    }

    /** De un invitado no se guarda ningún texto, solo el número de transacción. */
    public record GuestClaim(@NotBlank @Size(max = 64) String qrToken, @Size(max = 60) String reference) {
    }

    private final CheckoutService caja;
    private final GuestOrderService pedidos;
    private final ReceiptService comprobantes;

    public GuestOrderController(CheckoutService caja, GuestOrderService pedidos, ReceiptService comprobantes) {
        this.caja = caja;
        this.pedidos = pedidos;
        this.comprobantes = comprobantes;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public GuestOrder create(@Valid @RequestPart("order") NewOrder datos, @RequestPart("receipt") MultipartFile captura) {
        return caja.guest(datos, ImageFile.of(captura));
    }

    @PostMapping("/search")
    public GuestOrder search(@Valid @RequestBody GuestOrderSearch datos) {
        return pedidos.get(datos.qrToken());
    }

    @PostMapping("/claims")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void claim(@Valid @RequestBody GuestClaim datos) {
        comprobantes.claimAsGuest(datos.qrToken(), datos.reference());
    }
}
