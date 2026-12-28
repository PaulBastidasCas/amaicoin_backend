package ec.amaicoin.commerce.payment.api;

import ec.amaicoin.commerce.payment.application.ClaimSummary;
import ec.amaicoin.commerce.payment.application.ReceiptService;
import ec.amaicoin.commerce.payment.application.RejectedReceipt;
import ec.amaicoin.domain.enums.ReceiptClaimStatus;
import ec.amaicoin.web.support.CurrentSession;
import ec.amaicoin.web.support.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Los comprobantes rechazados: el estudiante reclama y el administrador responde. */
@RestController
public class ReceiptClaimController {

    /** Los dos datos son opcionales: ayudan a encontrar el pago. */
    public record Claim(@Size(max = 60) String reference, @Size(max = 300) String message) {
    }

    /** Si el dinero llegó, hace falta su número de transacción. */
    public record Resolution(@NotNull ReceiptClaimStatus outcome, @NotBlank @Size(max = 300) String answer,
            @Size(max = 60) String reference) {
    }

    private final ReceiptService comprobantes;

    public ReceiptClaimController(ReceiptService comprobantes) {
        this.comprobantes = comprobantes;
    }

    @GetMapping("/api/student/receipts")
    public PageResponse<RejectedReceipt> rejected(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size, JwtAuthenticationToken sesion) {
        return comprobantes.rejected(CurrentSession.of(sesion).userId(), PageResponse.request(page, size));
    }

    @PostMapping("/api/student/receipts/{orderId}/claim")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void claim(@PathVariable UUID orderId, @Valid @RequestBody Claim datos) {
        comprobantes.claim(orderId, datos.reference(), datos.message());
    }

    @GetMapping("/api/admin/receipt-claims")
    public PageResponse<ClaimSummary> claims(@RequestParam(defaultValue = "true") boolean open,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return comprobantes.claims(open, PageResponse.request(page, size));
    }

    @PostMapping("/api/admin/receipt-claims/{claimId}/resolve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resolve(@PathVariable UUID claimId, @Valid @RequestBody Resolution datos) {
        comprobantes.resolve(claimId, datos.outcome(), datos.answer(), datos.reference());
    }
}
