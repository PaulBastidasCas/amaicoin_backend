package ec.amaicoin.economy.wallet.api;

import ec.amaicoin.economy.wallet.application.CoinMovement;
import ec.amaicoin.economy.wallet.application.WalletService;
import ec.amaicoin.economy.wallet.application.WalletSummary;
import ec.amaicoin.web.support.CurrentSession;
import ec.amaicoin.web.support.PageResponse;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/student/wallet")
public class WalletController {

    private final WalletService billetera;

    public WalletController(WalletService billetera) {
        this.billetera = billetera;
    }

    @GetMapping
    public WalletSummary get(JwtAuthenticationToken sesion) {
        return billetera.get(CurrentSession.of(sesion).userId());
    }

    @GetMapping("/history")
    public PageResponse<CoinMovement> history(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size, JwtAuthenticationToken sesion) {
        return billetera.history(CurrentSession.of(sesion).userId(), PageResponse.request(page, size));
    }
}
