package ec.amaicoin.economy.profitability.infrastructure;

import ec.amaicoin.db.report.ReportQueries;
import ec.amaicoin.economy.profitability.infrastructure.Guardrail.Status;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Las consultas {@code rentabilidad_mensual}, {@code indicadores_mensuales}, {@code simulador_economico} y {@code guardarrailes}. */
@Component
public class ProfitabilityReader {

    private final ReportQueries reportes;

    public ProfitabilityReader(ReportQueries reportes) {
        this.reportes = reportes;
    }

    public List<MonthlyProfit> profit(LocalDate desde, LocalDate hasta) {
        return reportes.listBetween("rentabilidad_mensual", "month", MonthlyProfit.class, desde, hasta);
    }

    public List<MonthlyIndicators> indicators(LocalDate desde, LocalDate hasta) {
        return reportes.listBetween("indicadores_mensuales", "month", MonthlyIndicators.class, desde, hasta);
    }

    public List<Guardrail> guardrails() {
        return reportes.list("guardarrailes", (fila, n) -> new Guardrail(fila.getInt("rule_no"), fila.getString("rule"),
                fila.getString("current_value"), estado(fila.getString("status"))), Map.of());
    }

    public Simulation simulate(SimulationInput s) {
        return reportes.list("simulador_economico", (fila, n) -> resultado(fila), Map.of(
                "ventas", s.salesUsd(), "margen_pct", s.grossMarginPct(), "no_usado_pct", s.unusedCoinsPct(),
                "tc_extra", s.extraCoins(), "miembros", s.passMembers(), "ventas_miembros_pct", s.memberSalesPct(),
                "referidos", s.paidReferrals())).getFirst();
    }

    private static Status estado(String texto) {
        return switch (texto) {
            case "OK" -> Status.OK;
            case "REVISAR" -> Status.REVIEW;
            case "ALERTA" -> Status.ALERT;
            case "SIN DATOS" -> Status.NO_DATA;
            default -> throw new IllegalStateException("Estado de guardarraíl desconocido: " + texto);
        };
    }

    private static Simulation resultado(ResultSet fila) throws SQLException {
        return new Simulation(fila.getBigDecimal("ventas_usd"), fila.getBigDecimal("margen_bruto_usd"),
                fila.getBigDecimal("ingreso_pase_usd"), fila.getBigDecimal("tc_emitido"),
                fila.getBigDecimal("tc_gastado"), fila.getBigDecimal("tc_no_usado"),
                fila.getBigDecimal("valor_entregado_usd"), fila.getBigDecimal("costo_fidelizacion_usd"),
                fila.getBigDecimal("margen_final_usd"), fila.getBigDecimal("costo_pct_ventas"));
    }
}
