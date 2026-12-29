package ec.amaicoin.economy.profitability.api;

import ec.amaicoin.economy.profitability.application.SettingInfo;
import ec.amaicoin.economy.profitability.application.SettingsService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/settings")
public class SettingsController {

    /** Los dos van como texto, igual que en la lista. {@code previousValue} es el que se leyó antes de editar. */
    public record SettingChange(@NotNull @Size(max = 500) String value, @NotNull String previousValue) {
    }

    private final SettingsService parametros;

    public SettingsController(SettingsService parametros) {
        this.parametros = parametros;
    }

    @GetMapping
    public List<SettingInfo> list() {
        return parametros.list();
    }

    /** El cambio vale desde ese momento. Su historial está en {@code /api/admin/audit?table=app_settings}. */
    @PutMapping("/{key}")
    public SettingInfo update(@PathVariable String key, @Valid @RequestBody SettingChange datos) {
        return parametros.update(key, datos.value(), datos.previousValue());
    }
}
