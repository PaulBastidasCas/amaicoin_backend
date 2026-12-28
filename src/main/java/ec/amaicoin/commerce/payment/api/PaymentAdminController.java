package ec.amaicoin.commerce.payment.api;

import ec.amaicoin.commerce.payment.application.PendingReceipt;
import ec.amaicoin.commerce.payment.application.ReceiptLink;
import ec.amaicoin.commerce.payment.application.ReceiptService;
import ec.amaicoin.web.support.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/payments")
public class PaymentAdminController {

    /** El número de transacción que muestra DeUna. */
    public record Validation(@NotBlank @Size(max = 60) String reference) {
    }

    /** {@code fake}: si cuenta como comprobante falso. Hay que decirlo siempre, porque puede suspender al estudiante. */
    public record Rejection(@NotNull Boolean fake) {
    }

    private final ReceiptService comprobantes;

    public PaymentAdminController(ReceiptService comprobantes) {
        this.comprobantes = comprobantes;
    }

    @GetMapping
    public PageResponse<PendingReceipt> pending(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return comprobantes.pending(PageResponse.request(page, size));
    }

    @GetMapping("/{orderId}/receipt")
    public ResponseEntity<ReceiptLink> receipt(@PathVariable UUID orderId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(comprobantes.link(orderId));
    }

    @PostMapping("/{orderId}/validate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void validate(@PathVariable UUID orderId, @Valid @RequestBody Validation datos) {
        comprobantes.validate(orderId, datos.reference());
    }

    @PostMapping("/{orderId}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reject(@PathVariable UUID orderId, @Valid @RequestBody Rejection datos) {
        comprobantes.reject(orderId, datos.fake());
    }
}
