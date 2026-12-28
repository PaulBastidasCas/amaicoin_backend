package ec.amaicoin.economy.wallet.api;

import ec.amaicoin.economy.wallet.application.CoinAdjustment;
import ec.amaicoin.economy.wallet.application.CoinMovement;
import ec.amaicoin.economy.wallet.application.WalletService;
import ec.amaicoin.economy.wallet.application.WalletService.AdjustmentResult;
import ec.amaicoin.web.support.PageResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/coin-adjustments")
public class CoinAdminController {

    private final WalletService billetera;

    public CoinAdminController(WalletService billetera) {
        this.billetera = billetera;
    }

    /** Los movimientos de un estudiante, para revisarlos antes de corregir. */
    @GetMapping
    public PageResponse<CoinMovement> history(@RequestParam UUID userId, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return billetera.history(userId, PageResponse.request(page, size));
    }

    @PostMapping
    public AdjustmentResult adjust(@Valid @RequestBody CoinAdjustment datos) {
        return billetera.adjust(datos);
    }
}
