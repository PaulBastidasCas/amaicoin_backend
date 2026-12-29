package ec.amaicoin.economy.profitability.api;

import ec.amaicoin.economy.profitability.application.PublicConfig;
import ec.amaicoin.economy.profitability.application.SettingsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public/config")
public class PublicConfigController {

    private final SettingsService parametros;

    public PublicConfigController(SettingsService parametros) {
        this.parametros = parametros;
    }

    /** Sin sesión: también lo necesitan un invitado y quien todavía no ingresa. */
    @GetMapping
    public PublicConfig get() {
        return parametros.publicConfig();
    }
}
