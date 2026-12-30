package ec.amaicoin.economy.profitability.application;

import ec.amaicoin.db.api.CommonDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.economy.profitability.infrastructure.Guardrail;
import ec.amaicoin.economy.profitability.infrastructure.MonthlyIndicators;
import ec.amaicoin.economy.profitability.infrastructure.MonthlyProfit;
import ec.amaicoin.economy.profitability.infrastructure.ProfitabilityReader;
import ec.amaicoin.economy.profitability.infrastructure.Simulation;
import ec.amaicoin.economy.profitability.infrastructure.SimulationInput;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Si el negocio gana y cuánto cuesta la fidelización (RF-MON-08.5, RF-MON-08.6, RF-MON-08.8 y RF-MON-08.9). */
@Service
@DbRetry
@Transactional(readOnly = true)
public class ProfitabilityService {

    private final CommonDb db;
    private final ProfitabilityReader lector;

    public ProfitabilityService(CommonDb db, ProfitabilityReader lector) {
        this.db = db;
        this.lector = lector;
    }

    /** Los últimos meses con movimiento, incluido este. Del más nuevo al más antiguo. */
    public List<MonthlyProfit> profit(int meses) {
        LocalDate hoy = db.today();
        return lector.profit(primerMes(hoy, meses), hoy);
    }

    public List<MonthlyIndicators> indicators(int meses) {
        LocalDate hoy = db.today();
        return lector.indicators(primerMes(hoy, meses), hoy);
    }

    public List<Guardrail> guardrails() {
        return lector.guardrails();
    }

    public Simulation simulate(SimulationInput supuestos) {
        return lector.simulate(supuestos);
    }

    private static LocalDate primerMes(LocalDate hoy, int meses) {
        return hoy.withDayOfMonth(1).minusMonths(meses - 1L);
    }
}
