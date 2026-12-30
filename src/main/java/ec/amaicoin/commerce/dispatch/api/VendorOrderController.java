package ec.amaicoin.commerce.dispatch.api;

import ec.amaicoin.commerce.dispatch.application.DispatchService;
import ec.amaicoin.commerce.dispatch.application.VendorOrder;
import ec.amaicoin.db.api.commerce.OrderTicketRow;
import ec.amaicoin.web.support.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/vendor/orders")
public class VendorOrderController {

    /** El QR o el código secreto. */
    public record Search(@Size(max = 100) String code) {
    }

    public record Dispatch(@Size(max = 100) String code, UUID cartId) {
    }

    private final DispatchService despacho;

    public VendorOrderController(DispatchService despacho) {
        this.despacho = despacho;
    }

    @GetMapping
    public PageResponse<VendorOrder> pending(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return despacho.pending(PageResponse.request(page, size));
    }

    /** Es un POST para que el código no quede escrito en la dirección ni en los registros. */
    @PostMapping("/search")
    public List<VendorOrder> search(@Valid @RequestBody Search datos) {
        return despacho.find(datos.code());
    }

    @PostMapping("/{id}/dispatch")
    public OrderTicketRow dispatch(@PathVariable UUID id, @Valid @RequestBody Dispatch datos) {
        return despacho.dispatch(id, datos.code(), datos.cartId());
    }
}
