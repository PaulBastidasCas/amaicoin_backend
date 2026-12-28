package ec.amaicoin.economy.promotion.api;

import ec.amaicoin.economy.promotion.application.PromotionOffer;
import ec.amaicoin.economy.promotion.application.PromotionService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/student/promotions")
public class PromotionController {

    private final PromotionService promociones;

    public PromotionController(PromotionService promociones) {
        this.promociones = promociones;
    }

    @GetMapping
    public List<PromotionOffer> current() {
        return promociones.current();
    }
}
