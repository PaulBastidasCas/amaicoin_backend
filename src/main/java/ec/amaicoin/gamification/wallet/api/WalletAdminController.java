package ec.amaicoin.gamification.wallet.api;

import ec.amaicoin.gamification.wallet.application.GameProfileService;
import ec.amaicoin.gamification.wallet.application.WalletAdjustment;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/wallet-adjustments")
public class WalletAdminController {

    /** {@code applied} es falso si ese ajuste ya se había hecho. */
    public record Adjusted(boolean applied) {
    }

    private final GameProfileService perfil;

    public WalletAdminController(GameProfileService perfil) {
        this.perfil = perfil;
    }

    @PostMapping
    public Adjusted adjust(@Valid @RequestBody WalletAdjustment datos) {
        return new Adjusted(perfil.adjust(datos));
    }
}
