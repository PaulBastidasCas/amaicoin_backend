package ec.amaicoin.commerce.cash.api;

import ec.amaicoin.commerce.cash.application.DirectSaleService;
import ec.amaicoin.commerce.cash.application.SaleLine;
import ec.amaicoin.commerce.cash.infrastructure.DirectSaleRow;
import ec.amaicoin.commerce.cash.infrastructure.SellableProduct;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/vendor/direct-sales")
public class DirectSaleController {

    /** {@code requestKey} la genera la PWA una vez por venta: un doble toque no la registra dos veces. */
    public record NewSale(@NotNull UUID cashSessionId, @NotEmpty @Size(max = 30) List<@NotNull @Valid SaleLine> items,
            @NotNull @Pattern(regexp = "[A-Za-z0-9_.:-]{8,80}") String requestKey) {
    }

    public record Voiding(@NotBlank @Size(max = 200) String note) {
    }

    private final DirectSaleService ventas;

    public DirectSaleController(DirectSaleService ventas) {
        this.ventas = ventas;
    }

    @GetMapping
    public List<DirectSaleRow> list(@RequestParam UUID cashSessionId) {
        return ventas.list(cashSessionId);
    }

    @GetMapping("/products")
    public List<SellableProduct> products(@RequestParam UUID cashSessionId) {
        return ventas.sellable(cashSessionId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public List<DirectSaleRow> register(@Valid @RequestBody NewSale datos) {
        return ventas.register(datos.cashSessionId(), datos.items(), datos.requestKey());
    }

    @PostMapping("/{id}/void")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void voidSale(@PathVariable UUID id, @Valid @RequestBody Voiding datos) {
        ventas.voidSale(id, datos.note());
    }
}
