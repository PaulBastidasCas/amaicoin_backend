package ec.amaicoin.commerce.order.api;

import ec.amaicoin.commerce.order.application.GuestOrder;
import ec.amaicoin.commerce.order.application.GuestOrderService;
import ec.amaicoin.commerce.order.application.NewOrder;
import ec.amaicoin.commerce.payment.application.ReceiptService;
import ec.amaicoin.commerce.payment.application.ReceiptUploadService;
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

    /** De qué pedido es la captura, y el número de transacción que muestra DeUna. */
    public record GuestReceiptData(@NotBlank @Size(max = 64) String qrToken, @NotBlank @Size(max = 40) String reference) {
    }

    /** {@code late}: el apartado ya había vencido. El pedido no revive, y un administrador revisa el pago para devolverlo. */
    public record SentGuestReceipt(boolean late, GuestOrder order) {
    }

    /** De un invitado no se guarda ningún texto, solo el número de transacción. */
    public record GuestClaim(@NotBlank @Size(max = 64) String qrToken, @Size(max = 60) String reference) {
    }

    private final GuestOrderService pedidos;
    private final ReceiptUploadService capturas;
    private final ReceiptService comprobantes;

    public GuestOrderController(GuestOrderService pedidos, ReceiptUploadService capturas, ReceiptService comprobantes) {
        this.pedidos = pedidos;
        this.capturas = capturas;
        this.comprobantes = comprobantes;
    }

    /** Queda apartado: la PWA guarda el {@code qrToken} y solo entonces muestra a dónde transferir. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GuestOrder create(@Valid @RequestBody NewOrder datos) {
        return pedidos.create(datos);
    }

    /** La parte «data» lleva el QR y el número en JSON, y «receipt», la imagen. Se puede repetir. */
    @PostMapping(path = "/receipt", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SentGuestReceipt sendReceipt(@Valid @RequestPart("data") GuestReceiptData datos,
            @RequestPart("receipt") MultipartFile captura) {
        boolean tarde = capturas.sendAsGuest(datos.qrToken(), datos.reference(), ImageFile.of(captura)).late();
        return new SentGuestReceipt(tarde, pedidos.get(datos.qrToken()));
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
