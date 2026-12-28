package ec.amaicoin.economy.profitability.api;

import ec.amaicoin.economy.profitability.application.ProfitabilityService;
import ec.amaicoin.economy.profitability.infrastructure.Guardrail;
import ec.amaicoin.economy.profitability.infrastructure.MonthlyIndicators;
import ec.amaicoin.economy.profitability.infrastructure.MonthlyProfit;
import ec.amaicoin.economy.profitability.infrastructure.Simulation;
import ec.amaicoin.economy.profitability.infrastructure.SimulationInput;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/profitability")
public class ProfitabilityController {

    private static final int MAX_MESES = 60;

    private final ProfitabilityService rentabilidad;

    public ProfitabilityController(ProfitabilityService rentabilidad) {
        this.rentabilidad = rentabilidad;
    }

    /** Fuera de rango, {@code months} usa el valor permitido más cercano. */
    @GetMapping("/monthly")
    public List<MonthlyProfit> monthly(@RequestParam(defaultValue = "12") int months) {
        return rentabilidad.profit(Math.clamp(months, 1, MAX_MESES));
    }

    @GetMapping("/indicators")
    public List<MonthlyIndicators> indicators(@RequestParam(defaultValue = "12") int months) {
        return rentabilidad.indicators(Math.clamp(months, 1, MAX_MESES));
    }

    @GetMapping("/guardrails")
    public List<Guardrail> guardrails() {
        return rentabilidad.guardrails();
    }

    /** Solo calcula: no guarda ni cambia nada. */
    @PostMapping("/simulation")
    public Simulation simulate(@Valid @RequestBody SimulationInput supuestos) {
        return rentabilidad.simulate(supuestos);
    }
}
