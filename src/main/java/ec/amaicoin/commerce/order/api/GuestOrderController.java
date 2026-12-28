package ec.amaicoin.commerce.order.api;

import ec.amaicoin.commerce.order.application.CheckoutService;
import ec.amaicoin.commerce.order.application.GuestOrder;
import ec.amaicoin.commerce.order.application.GuestOrderService;
import ec.amaicoin.commerce.order.application.NewOrder;
import ec.amaicoin.commerce.payment.application.ReceiptService;
import ec.amaicoin.files.ImageFile;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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

    /** De un invitado no se guarda ningún texto, solo el número de transacción. */
    public record GuestClaim(@Size(max = 60) String reference) {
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

    @GetMapping("/{qrToken}")
    public GuestOrder get(@PathVariable String qrToken) {
        return pedidos.get(qrToken);
    }

    @PostMapping("/{qrToken}/claim")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void claim(@PathVariable String qrToken, @Valid @RequestBody GuestClaim datos) {
        comprobantes.claimAsGuest(qrToken, datos.reference());
    }
}
