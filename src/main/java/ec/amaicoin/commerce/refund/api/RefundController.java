package ec.amaicoin.commerce.refund.api;

import ec.amaicoin.commerce.refund.application.PendingRefund;
import ec.amaicoin.commerce.refund.application.RefundService;
import ec.amaicoin.db.api.commerce.OrderTicketRow;
import ec.amaicoin.domain.enums.RefundMethod;
import ec.amaicoin.web.support.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/refunds")
public class RefundController {

    /** {@code method}: DEUNA o CASH. */
    public record Refund(@NotNull RefundMethod method, @NotBlank @Size(max = 60) String reference) {
    }

    /** {@code fake} se dice siempre, porque puede suspender al estudiante. */
    public record Missing(@NotBlank @Size(max = 200) String note, @NotNull Boolean fake) {
    }

    private final RefundService devoluciones;

    public RefundController(RefundService devoluciones) {
        this.devoluciones = devoluciones;
    }

    @GetMapping
    public PageResponse<PendingRefund> pending(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return devoluciones.pending(PageResponse.request(page, size));
    }

    @PostMapping("/{orderId}")
    public OrderTicketRow register(@PathVariable UUID orderId, @Valid @RequestBody Refund datos) {
        return devoluciones.register(orderId, datos.method(), datos.reference());
    }

    @PostMapping("/{orderId}/missing")
    public OrderTicketRow markMissing(@PathVariable UUID orderId, @Valid @RequestBody Missing datos) {
        return devoluciones.markMissing(orderId, datos.note(), datos.fake());
    }
}
