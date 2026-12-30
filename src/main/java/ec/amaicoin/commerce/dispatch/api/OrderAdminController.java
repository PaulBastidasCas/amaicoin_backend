package ec.amaicoin.commerce.dispatch.api;

import ec.amaicoin.commerce.dispatch.application.DispatchService;
import ec.amaicoin.db.api.commerce.OrderTicketRow;
import ec.amaicoin.domain.enums.CancelReason;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Anular el pedido de otro es solo del administrador: un vendedor podía cobrarlo, anularlo y quedarse con el dinero (RF-PED-03.12). */
@RestController
@RequestMapping("/api/admin/orders")
public class OrderAdminController {

    public record Cancellation(@NotNull CancelReason reason) {
    }

    private final DispatchService despacho;

    public OrderAdminController(DispatchService despacho) {
        this.despacho = despacho;
    }

    @PostMapping("/{id}/cancel")
    public OrderTicketRow cancel(@PathVariable UUID id, @Valid @RequestBody Cancellation datos) {
        return despacho.cancel(id, datos.reason());
    }
}
