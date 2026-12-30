package ec.amaicoin.gamification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.jobs.CoinJobs;
import ec.amaicoin.jobs.RankingJobs;
import ec.amaicoin.jobs.RewardJobs;
import ec.amaicoin.support.StoreTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** RF-GAM-03 y RF-GAM-05: los premios físicos por retirar y los cierres de los rankings. */
class RewardTest extends StoreTest {

    @Autowired
    private RewardJobs premios;

    @Autowired
    private RankingJobs rankings;

    @Autowired
    private CoinJobs monedas;

    /** RF-AUT-02.13: un panel que quedó abierto no regala nada. */
    @Test
    void regalarPideElPin() throws Exception {
        Tienda tienda = nuevaTienda(5);
        Dispositivo ana = clienteNuevo();
        api.perform(con(administradorSinConfirmar(), conJson(post("/api/admin/rewards"), """
                {"userId":"%s","productId":"%s","quantity":20,"note":"Regalo","requestKey":"%s"}"""
                .formatted(ana.usuario(), tienda.producto(), UUID.randomUUID())))).andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("AP018"));
        suyos(ana).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void unPremioVenceYElAdministradorLeDaOtroPlazo() throws Exception {
        Tienda tienda = nuevaTienda(5);
        Dispositivo ana = clienteNuevo();
        String clave = UUID.randomUUID().toString();
        regalar(ana, tienda, clave).andExpect(status().isOk()).andExpect(jsonPath("$.granted").value(true));
        regalar(ana, tienda, clave).andExpect(status().isOk()).andExpect(jsonPath("$.granted").value(false));
        String premio = valor(suyos(ana).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].productName").value("Agua"))
                .andExpect(jsonPath("$[0].status").value("AVAILABLE")).andReturn().getResponse(), "id");
        ampliar(premio, 1).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP007"));

        sinReglas("UPDATE user_rewards SET expires_at = now() - interval '1 hour' WHERE id = ?::uuid RETURNING id", premio);
        premios.expireRewards();
        suyos(ana).andExpect(jsonPath("$[0].status").value("EXPIRED"));
        ampliar(premio, 10).andExpect(status().isNoContent());

        // Se retira en un pedido, como una línea gratuita.
        api.perform(con(ana, conJson(post("/api/student/orders"), """
                {"paymentMethod":"CASH","requestKey":"%s","scheduleId":"%s","serviceDate":"%s",
                 "items":[{"rewardId":"%s","quantity":1}]}"""
                .formatted(UUID.randomUUID(), tienda.turno(), tienda.dia(), premio)))).andExpect(status().isCreated());
        suyos(ana).andExpect(jsonPath("$[0].status").value("RESERVED"));
        api.perform(con(ana, get("/api/admin/rewards").param("userId", ana.usuario().toString())))
                .andExpect(status().isForbidden());
    }

    @Test
    void cerrarDosVecesUnRankingNoPremiaDosVeces() throws Exception {
        for (int i = 0; i < 2; i++) {
            rankings.closeWeeklyPoints();
            rankings.closeWeeklyGames();
            rankings.closeMonthlyAvatar();
            monedas.expireInactiveCoins();
        }
        assertThat(consultaComoPropietario("SELECT count(*) FROM ranking_closures WHERE kind = 'WEEKLY_POINTS'"
                + " AND period_start = fn_week_start(fn_local_today()) - 7")).isEqualTo("1");
        Dispositivo ana = nuevoEstudiante();
        api.perform(con(ana, get("/api/student/rankings/weekly"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.top").isArray()).andExpect(jsonPath("$.mine").isEmpty());
        api.perform(con(ana, get("/api/student/rankings/podiums"))).andExpect(status().isOk());
        api.perform(con(ana, get("/api/student/rankings/podiums").param("game", "bloques"))).andExpect(status().isOk());
    }

    private ResultActions regalar(Dispositivo aQuien, Tienda tienda, String clave) throws Exception {
        return api.perform(con(administrador(), conJson(post("/api/admin/rewards"), """
                {"userId":"%s","productId":"%s","quantity":1,"note":"Concurso","requestKey":"%s"}"""
                .formatted(aQuien.usuario(), tienda.producto(), clave))));
    }

    private ResultActions suyos(Dispositivo quien) throws Exception {
        return api.perform(con(quien, get("/api/student/rewards"))).andExpect(status().isOk());
    }

    private ResultActions ampliar(String premio, int dias) throws Exception {
        return api.perform(con(administrador(), conJson(post("/api/admin/rewards/{id}/extend", premio),
                "{\"days\":" + dias + ",\"note\":\"Faltó stock\"}")));
    }
}
