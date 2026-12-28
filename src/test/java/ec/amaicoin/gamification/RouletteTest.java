package ec.amaicoin.gamification;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.StoreTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** RF-GAM-02: un giro gratis al día, giros extra ganados y los premios que configura el administrador. */
class RouletteTest extends StoreTest {

    @Test
    void unGiroGratisAlDiaYLosExtraSeGanan() throws Exception {
        girar(nuevoEstudiante(), false).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AP017"));
        Dispositivo ana = clienteConMonedas("1");
        api.perform(con(ana, get("/api/student/roulette/odds"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].probabilityPct").isNumber());
        perfil(ana).andExpect(jsonPath("$.freeSpinAvailable").value(true)).andExpect(jsonPath("$.dailyStreak").value(0));

        girar(ana, false).andExpect(status().isOk()).andExpect(jsonPath("$.prizeLabel").isNotEmpty())
                .andExpect(jsonPath("$.usedFreeSpin").value(true)).andExpect(jsonPath("$.dailyStreak").value(1));
        girar(ana, false).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP009"));
        perfil(ana).andExpect(jsonPath("$.freeSpinAvailable").value(false));

        api.perform(con(administrador(), conJson(post("/api/admin/wallet-adjustments"), """
                {"userId":"%s","currency":"SPINS","delta":1,"note":"Regalo","requestKey":"%s"}"""
                .formatted(ana.usuario(), UUID.randomUUID())))).andExpect(status().isOk());
        girar(ana, true).andExpect(status().isOk()).andExpect(jsonPath("$.usedFreeSpin").value(false));
        api.perform(con(ana, get("/api/student/roulette/spins"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2)).andExpect(jsonPath("$.items[0].free").value(false));
        api.perform(con(ana, get("/api/student/game-profile/prizes"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isNotEmpty());
    }

    @Test
    void elPaseNoSeSorteaYUnPremioSeDesactiva() throws Exception {
        Dispositivo admin = administrador();
        String pase = consultaComoPropietario("SELECT id FROM products WHERE type = 'PASS' LIMIT 1");
        api.perform(con(admin, conJson(post("/api/admin/roulette-prizes"), premio("\"" + pase + "\"", "1"))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP007"));
        api.perform(con(admin, conJson(post("/api/admin/roulette-prizes"), premio("null", "0"))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("weight"));
        String nuevo = valor(api.perform(con(admin, conJson(post("/api/admin/roulette-prizes"), premio("null", "0.001"))))
                .andExpect(status().isCreated()).andReturn().getResponse(), "id");
        api.perform(con(admin, conJson(put("/api/admin/roulette-prizes/{id}", nuevo),
                        premio("null", "0.001").replace("true", "false"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        api.perform(con(nuevoEstudiante(), get("/api/student/roulette/odds")))
                .andExpect(jsonPath("$[?(@.prizeId == '" + nuevo + "')]").isEmpty());
        api.perform(con(admin, get("/api/admin/roulette-prizes"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.id == '" + nuevo + "')]").isNotEmpty());
    }

    private ResultActions girar(Dispositivo quien, boolean extra) throws Exception {
        return api.perform(con(quien, conJson(post("/api/student/roulette/spin"), "{\"extra\":" + extra + "}")));
    }

    private ResultActions perfil(Dispositivo quien) throws Exception {
        return api.perform(con(quien, get("/api/student/game-profile"))).andExpect(status().isOk());
    }

    private static String premio(String producto, String peso) {
        return """
                {"label":"Sigue participando","tier":"NADA","productId":%s,"quantity":1,"weight":%s,"active":true}"""
                .formatted(producto, peso);
    }
}
