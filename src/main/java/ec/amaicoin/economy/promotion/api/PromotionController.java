package ec.amaicoin.economy.promotion.api;

import ec.amaicoin.economy.promotion.application.PromotionOffer;
import ec.amaicoin.economy.promotion.application.PromotionService;
import ec.amaicoin.web.support.PublicCache;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PromotionController {

    private final PromotionService promociones;
    private final PublicCache recordado;

    public PromotionController(PromotionService promociones, PublicCache recordado) {
        this.promociones = promociones;
        this.recordado = recordado;
    }

    /** Las que ve un invitado: todas menos las del Pase. Para comprarlas crea una cuenta (AP022). */
    @GetMapping("/api/public/promotions")
    public List<PromotionOffer> guest() {
        return recordado.get("promotions", promociones::current);
    }

    /** Incluye las del Pase, si lo tiene, y los cupos que le quedan. */
    @GetMapping("/api/student/promotions")
    public List<PromotionOffer> current() {
        return promociones.current();
    }
}
