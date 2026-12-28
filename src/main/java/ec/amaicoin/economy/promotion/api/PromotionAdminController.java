package ec.amaicoin.economy.promotion.api;

import ec.amaicoin.economy.promotion.application.PromotionData;
import ec.amaicoin.economy.promotion.application.PromotionPrice;
import ec.amaicoin.economy.promotion.application.PromotionService;
import ec.amaicoin.economy.promotion.application.PromotionSummary;
import ec.amaicoin.economy.promotion.infrastructure.PromotionItem;
import ec.amaicoin.web.support.CurrentSession;
import ec.amaicoin.web.support.PageResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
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
@RequestMapping("/api/admin/promotions")
public class PromotionAdminController {

    private final PromotionService promociones;

    public PromotionAdminController(PromotionService promociones) {
        this.promociones = promociones;
    }

    @GetMapping
    public PageResponse<PromotionSummary> list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return promociones.list(PageResponse.request(page, size));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PromotionSummary create(@Valid @RequestBody PromotionData datos, JwtAuthenticationToken sesion) {
        return promociones.create(CurrentSession.of(sesion).userId(), datos);
    }

    @PutMapping("/{id}")
    public PromotionSummary update(@PathVariable UUID id, @Valid @RequestBody PromotionData datos) {
        return promociones.update(id, datos);
    }

    @GetMapping("/{id}/products")
    public List<PromotionItem> items(@PathVariable UUID id) {
        return promociones.items(id);
    }

    @PutMapping("/{id}/products/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setProduct(@PathVariable UUID id, @PathVariable UUID productId, @Valid @RequestBody PromotionPrice datos) {
        promociones.setProduct(id, productId, datos);
    }
}
