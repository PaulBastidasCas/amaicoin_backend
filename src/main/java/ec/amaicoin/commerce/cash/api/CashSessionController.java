package ec.amaicoin.commerce.cash.api;

import ec.amaicoin.commerce.cash.application.CashSessionService;
import ec.amaicoin.commerce.cash.application.CashSessionSummary;
import ec.amaicoin.commerce.cash.application.CountedProduct;
import ec.amaicoin.commerce.cash.infrastructure.CartTurn;
import ec.amaicoin.db.api.commerce.ProductToCountRow;
import ec.amaicoin.web.support.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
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

/** Las dos rutas hacen lo mismo: el vendedor ve las cajas de sus carritos y el administrador, todas. */
@RestController
@RequestMapping({"/api/vendor/cash-sessions", "/api/admin/cash-sessions"})
public class CashSessionController {

    public record Opening(@NotNull UUID scheduleId,
            @NotNull @PositiveOrZero @Digits(integer = 5, fraction = 2) BigDecimal openingAmount) {
    }

    /** El efectivo y cada producto de {@code products-to-count}, con 0 si no queda ninguno. */
    public record Closing(@NotNull @PositiveOrZero @Digits(integer = 5, fraction = 2) BigDecimal countedAmount,
            @NotNull @Size(max = 500) List<@NotNull @Valid CountedProduct> products, @Size(max = 200) String note) {
    }

    private final CashSessionService cajas;

    public CashSessionController(CashSessionService cajas) {
        this.cajas = cajas;
    }

    /** Los turnos de hoy, para saber qué caja abrir. */
    @GetMapping("/turns")
    public List<CartTurn> turns() {
        return cajas.todayTurns();
    }

    @GetMapping
    public PageResponse<CashSessionSummary> list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return cajas.list(PageResponse.request(page, size));
    }

    @GetMapping("/{id}")
    public CashSessionSummary get(@PathVariable UUID id) {
        return cajas.get(id);
    }

    /** Lo que hay que contar para cerrarla. No dice cuántas unidades se esperan: así se cuentan de verdad. */
    @GetMapping("/{id}/products-to-count")
    public List<ProductToCountRow> productsToCount(@PathVariable UUID id) {
        return cajas.productsToCount(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CashSessionSummary open(@Valid @RequestBody Opening datos) {
        return cajas.open(datos.scheduleId(), datos.openingAmount());
    }

    @PostMapping("/{id}/close")
    public CashSessionSummary close(@PathVariable UUID id, @Valid @RequestBody Closing datos) {
        return cajas.close(id, datos.countedAmount(), datos.products(), datos.note());
    }
}
