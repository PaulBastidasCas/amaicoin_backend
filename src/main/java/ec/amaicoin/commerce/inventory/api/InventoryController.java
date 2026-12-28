package ec.amaicoin.commerce.inventory.api;

import ec.amaicoin.commerce.inventory.application.InventoryService;
import ec.amaicoin.commerce.inventory.application.MovementSummary;
import ec.amaicoin.commerce.inventory.application.StockChange;
import ec.amaicoin.domain.view.commerce.InventoryStatusRow;
import ec.amaicoin.web.support.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/inventory")
public class InventoryController {

    public record Minimum(@NotNull @PositiveOrZero Integer minStock) {
    }

    public record Stock(int stock) {
    }

    private final InventoryService inventario;

    public InventoryController(InventoryService inventario) {
        this.inventario = inventario;
    }

    @GetMapping
    public List<InventoryStatusRow> status(@RequestParam UUID cartId) {
        return inventario.status(cartId);
    }

    @GetMapping("/alerts")
    public List<InventoryStatusRow> alerts() {
        return inventario.alerts();
    }

    @GetMapping("/movements")
    public PageResponse<MovementSummary> movements(@RequestParam UUID cartId,
            @RequestParam(required = false) UUID productId, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return inventario.movements(cartId, productId, PageResponse.request(page, size));
    }

    @PostMapping("/movements")
    @ResponseStatus(HttpStatus.CREATED)
    public Stock adjust(@Valid @RequestBody StockChange datos) {
        return new Stock(inventario.adjust(datos));
    }

    @PutMapping("/{cartId}/{productId}/minimum")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setMinimum(@PathVariable UUID cartId, @PathVariable UUID productId, @Valid @RequestBody Minimum datos) {
        inventario.setMinimum(cartId, productId, datos.minStock());
    }
}
