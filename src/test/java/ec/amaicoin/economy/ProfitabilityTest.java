package ec.amaicoin.economy;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.StoreTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** RF-OPE-02.8 y RF-MON-08: los parámetros, la rentabilidad, el simulador y los guardarraíles. */
class ProfitabilityTest extends StoreTest {

    private static final String PUESTOS = "monthly_avatar_top_n";

    private Dispositivo admin;

    @BeforeEach
    void preparar() throws Exception {
        admin = administrador();
    }

    @Test
    void unParametroCambiaDentroDeSuRangoYQuedaEnLaBitacora() throws Exception {
        api.perform(con(admin, get("/api/admin/settings"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.key == '" + PUESTOS + "')].max").value(hasItem(50)))
                .andExpect(jsonPath("$[?(@.key == 'spin_sales_enabled')].locked").value(hasItem(true)));
        cambiar(PUESTOS, "4", "3").andExpect(status().isOk()).andExpect(jsonPath("$.value").value("4"));
        cambiar(PUESTOS, "5", "3").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
        for (String malo : new String[] {"0", "51", "muchos", ""}) {
            cambiar(PUESTOS, malo, "4").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP016"));
        }
        cambiar(PUESTOS, "3", "4").andExpect(status().isOk());
        api.perform(con(admin, get("/api/admin/audit").param("table", "app_settings"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].rowKey").value(PUESTOS))
                .andExpect(jsonPath("$.items[0].changes.value[0]").value("4"))
                .andExpect(jsonPath("$.items[0].changes.value[1]").value("3"));

        cambiar("spin_sales_enabled", "true", "false").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AP010"));
        cambiar("no_existe", "1", "1").andExpect(status().isNotFound());
        api.perform(con(nuevoEstudiante(), get("/api/admin/settings"))).andExpect(status().isForbidden());
    }

    /** Con un panel que quedó abierto se apagaba el PIN de los pagos o se subía un premio. */
    @Test
    void unParametroSensiblePideElPinYLosDemasNo() throws Exception {
        admin = administradorSinConfirmar();
        cambiar("wallet_pin_required", "false", "true").andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("AP018"));
        cambiar(PUESTOS, "0", "3").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP016"));
        cambiar("reward_expiry_days", "8", "7").andExpect(status().isOk());
        cambiar("reward_expiry_days", "7", "8").andExpect(status().isOk());
    }

    /** 1.000 USD al 2 % son 18,18 TC, más 2,5 de los 5 referidos, que son dos premios cada uno, y 10 de los juegos: 30,68. */
    @Test
    void elSimuladorCalculaElCostoDeLaFidelizacion() throws Exception {
        simular(40).andExpect(status().isOk()).andExpect(jsonPath("$.grossMarginUsd").value(400.0))
                .andExpect(jsonPath("$.coinsIssued").value(30.68)).andExpect(jsonPath("$.coinsSpent").value(24.55))
                .andExpect(jsonPath("$.loyaltyCostUsd").value(16.2)).andExpect(jsonPath("$.finalMarginUsd").value(383.8));
        simular(120).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("grossMarginPct"));
    }

    /** RF-MON-10.5: 0,46 TC a cada uno son 1,012 USD, más de la mitad de una compra de 2,00. */
    @Test
    void losDosPremiosPorReferidoJuntosTienenTope() throws Exception {
        cambiar("referral_bonus_tc", "0.46", "0.25").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AP016"));
        cambiar("referral_min_order_usd", "1.00", "2.00").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AP016"));
        ver("guardrails").andExpect(jsonPath("$[1].status").value("OK"))
                .andExpect(jsonPath("$[1].currentValue").value("0.55 USD en monedas por una compra de 2.00 USD"));
    }

    @Test
    void unaEntregaCuentaEnLaRentabilidadDelMes() throws Exception {
        Tienda tienda = tiendaAbierta(5);
        entregarEnElCarrito(tienda, pedirEnEfectivo(clienteNuevo(), tienda, 2));
        ver("monthly").andExpect(jsonPath("$[0].goodsSoldMoneyUsd").value(greaterThanOrEqualTo(1.5), Double.class))
                .andExpect(jsonPath("$[0].linesWithoutCost").value(greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$[0].month").value(consultaComoPropietario("SELECT fn_month_start(fn_local_today())")));
        ver("indicators").andExpect(jsonPath("$[0].ordersDelivered").value(greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$[0].newUsers").value(greaterThanOrEqualTo(1)));
        ver("guardrails").andExpect(jsonPath("$.length()").value(8)).andExpect(jsonPath("$[1].status").value("OK"))
                .andExpect(jsonPath("$[3].status").value("OK"));
    }

    private ResultActions cambiar(String clave, String valor, String visto) throws Exception {
        return api.perform(con(admin, conJson(put("/api/admin/settings/{clave}", clave),
                "{\"value\":\"" + valor + "\",\"previousValue\":\"" + visto + "\"}")));
    }

    private ResultActions simular(int margen) throws Exception {
        return api.perform(con(admin, conJson(post("/api/admin/profitability/simulation"), """
                {"salesUsd":1000,"grossMarginPct":%d,"unusedCoinsPct":20,"extraCoins":10,"passMembers":0,
                 "memberSalesPct":0,"paidReferrals":5}""".formatted(margen))));
    }

    private ResultActions ver(String reporte) throws Exception {
        return api.perform(con(admin, get("/api/admin/profitability/" + reporte))).andExpect(status().isOk());
    }
}
