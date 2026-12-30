package ec.amaicoin.gamification;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.StoreTest;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** RF-GAM-06 a RF-GAM-10: configurar un juego, comprar para abrirlo, ganar, perder los corazones y revisar trampas. */
class GameTest extends StoreTest {

    private final String codigo = "prueba_" + UUID.randomUUID().toString().substring(0, 8);
    private final String suJuego = "$[?(@.code == '" + codigo + "')]";

    private Dispositivo admin;
    private Dispositivo ana;

    /** Con las reglas con que nace: 3 corazones al día, 60 segundos en fácil y un premio de 0,005 TC. */
    @BeforeEach
    void preparar() throws Exception {
        admin = administrador();
        ana = clienteConMonedas("1");
        comprarYRetirar(ana);                           // antes de crear el juego: así no gana un corazón extra en él
        api.perform(con(admin, conJson(post("/api/admin/games"), juego(true, null)))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.levels.length()").value(3));
        niveles("0.005", "0.015", 0).andExpect(status().isOk()).andExpect(jsonPath("$.levels[0].rewardTc").value(0.005))
                .andExpect(jsonPath("$.levels[0].difficulty.velocidad").value(1.5));
    }

    @Test
    void sinUnaCompraPagadaConDineroSeVenLosJuegosPeroNoSeJuega() throws Exception {
        Dispositivo leo = clienteConMonedas("1");
        juegos(leo).andExpect(jsonPath(suJuego + ".needsPurchase").value(hasItem(true)));
        empezar(leo, "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP015"))
                .andExpect(jsonPath("$.detail").value(containsString("primero retira una compra")));

        comprarYRetirar(leo);
        juegos(leo).andExpect(jsonPath(suJuego + ".needsPurchase").value(hasItem(false)));
        empezar(leo, "{}").andExpect(status().isCreated());
    }

    @Test
    void ganarPagaYDevuelveLosCorazones() throws Exception {
        // Compró 0,75 USD: jugando recupera hasta el 5 %, que son 0,034090 TC.
        juegos(ana).andExpect(jsonPath(suJuego + ".hearts").value(hasItem(3)))
                .andExpect(jsonPath(suJuego + ".coinsLeftToday").value(hasItem(0.03409)))
                .andExpect(jsonPath(suJuego + ".levels[0].unlocked").value(hasItem(true)))
                .andExpect(jsonPath(suJuego + ".levels[1].unlocked").value(hasItem(false)))
                .andExpect(jsonPath(suJuego + ".levels[0].difficulty.velocidad").value(hasItem(1.5)));
        api.perform(con(ana, get("/api/student/games/sessions/current"))).andExpect(status().isNoContent());
        empezar(ana, "{\"level\":\"MEDIUM\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP015"));

        String partida = valor(empezar(ana, "{}").andExpect(status().isCreated()).andExpect(jsonPath("$.level").value("EASY"))
                .andExpect(jsonPath("$.hearts").value(3)).andReturn().getResponse(), "id");
        empezar(ana, "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP015"));
        api.perform(con(ana, get("/api/student/games/sessions/current"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(partida));
        terminar(ana, partida, true, 100).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP015"));

        pasarUnMinuto(partida);
        terminar(ana, partida, true, 100).andExpect(status().isOk()).andExpect(jsonPath("$.won").value(true))
                .andExpect(jsonPath("$.storeCoin").value(0.005)).andExpect(jsonPath("$.heartsLeft").value(2));
        juegos(ana).andExpect(jsonPath(suJuego + ".hearts").value(hasItem(3)))
                .andExpect(jsonPath(suJuego + ".winStreak").value(hasItem(1)))
                .andExpect(jsonPath(suJuego + ".coinsLeftToday").value(hasItem(0.02909)))
                .andExpect(jsonPath(suJuego + ".weekPosition").value(hasItem(1)));
        api.perform(con(ana, get("/api/student/rankings/games/{codigo}", codigo))).andExpect(status().isOk())
                .andExpect(jsonPath("$.top[0].me").value(true)).andExpect(jsonPath("$.top[0].score").value(100))
                .andExpect(jsonPath("$.mine.position").value(1));
        // Sin señal, la PWA repite el envío: el mismo resultado y ni una moneda más.
        terminar(ana, partida, true, 100).andExpect(status().isOk()).andExpect(jsonPath("$.won").value(true))
                .andExpect(jsonPath("$.storeCoin").value(0.005));
        // 1 que tenía, 0,013636 que le devolvió su compra de 0,75 y 0,005 del juego.
        api.perform(con(ana, get("/api/student/wallet"))).andExpect(jsonPath("$.balance").value(1.018636));
    }

    /** RF-GAM-06.13: los juegos premian a quien compra. Con la última compra fuera de los 30 días, juega sin ganar monedas. */
    @Test
    void sinComprasRecientesSeJuegaSinGanarMonedas() throws Exception {
        sinReglas("UPDATE orders SET dispatched_at = dispatched_at - interval '31 days' WHERE user_id = ?::uuid RETURNING id",
                ana.usuario().toString());
        juegos(ana).andExpect(jsonPath(suJuego + ".needsPurchase").value(hasItem(false)))
                .andExpect(jsonPath(suJuego + ".coinsLeftToday").value(hasItem(0.0)));
        String partida = valor(empezar(ana, "{}").andExpect(status().isCreated()).andReturn().getResponse(), "id");
        pasarUnMinuto(partida);
        terminar(ana, partida, true, 100).andExpect(status().isOk()).andExpect(jsonPath("$.won").value(true))
                .andExpect(jsonPath("$.storeCoin").value(0.0));
    }

    @Test
    void abandonarGastaLosCorazones() throws Exception {
        String partida = valor(empezar(ana, "{}").andReturn().getResponse(), "id");
        api.perform(con(ana, post("/api/student/games/sessions/{id}/abandon", partida))).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ABANDONED"));
        empezar(ana, "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP006"));

        String clave = UUID.randomUUID().toString();
        regalarCorazones(clave).andExpect(status().isOk()).andExpect(jsonPath("$.applied").value(true));
        regalarCorazones(clave).andExpect(status().isOk()).andExpect(jsonPath("$.applied").value(false));
        juegos(ana).andExpect(jsonPath(suJuego + ".extraHearts").value(hasItem(2)));
        empezar(ana, "{}").andExpect(status().isCreated()).andExpect(jsonPath("$.hearts").value(2));
    }

    @Test
    void unPuntajeImposibleNoGanaYQuedaPorRevisar() throws Exception {
        String partida = valor(empezar(ana, "{}").andReturn().getResponse(), "id");
        pasarUnMinuto(partida);
        terminar(ana, partida, true, 99_999_999).andExpect(status().isOk()).andExpect(jsonPath("$.won").value(false))
                .andExpect(jsonPath("$.storeCoin").value(0.0));
        String suPartida = "$[?(@.sessionId == '" + partida + "')]";
        api.perform(con(admin, get("/api/admin/games/reports/sessions"))).andExpect(status().isOk())
                .andExpect(jsonPath(suPartida + ".flagged").value(hasItem(true)))
                .andExpect(jsonPath(suPartida + ".details.lineas").value(hasItem(4)));
        api.perform(con(admin, get("/api/admin/games/reports/usage"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.gameCode == '" + codigo + "' && @.level == 'EASY')].flagged").value(hasItem(1)));
        api.perform(con(admin, get("/api/admin/games/reports/players"))).andExpect(status().isOk());

        anular(partida).andExpect(status().isNoContent());
        anular(partida).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP015"));
        api.perform(con(admin, conJson(post("/api/admin/games/{codigo}/players/{id}/reset", codigo, ana.usuario()),
                "{\"note\":\"Trampa\"}"))).andExpect(status().isNoContent());
        api.perform(con(ana, get("/api/admin/games"))).andExpect(status().isForbidden());
    }

    @Test
    void lasReglasIncoherentesSeRechazanYUnJuegoApagadoNoSeJuega() throws Exception {
        niveles("0.02", "0.01", 1).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP016"));
        niveles("0.005", "0.015", 0).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
        api.perform(con(admin, conJson(post("/api/admin/games"), juego(true, null)))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE"));
        api.perform(con(admin, conJson(put("/api/admin/games/{codigo}", codigo), juego(false, 0L)))).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        juegos(ana).andExpect(jsonPath(suJuego).isEmpty());
        empezar(ana, "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP015"));
    }

    private ResultActions juegos(Dispositivo quien) throws Exception {
        return api.perform(con(quien, get("/api/student/games"))).andExpect(status().isOk());
    }

    private ResultActions empezar(Dispositivo quien, String datos) throws Exception {
        return api.perform(con(quien, conJson(post("/api/student/games/{codigo}/sessions", codigo), datos)));
    }

    private ResultActions terminar(Dispositivo quien, String partida, boolean gano, int puntaje) throws Exception {
        return api.perform(con(quien, conJson(post("/api/student/games/sessions/{id}/finish", partida), """
                {"won":%s,"score":%d,"heartsLeft":2,"details":{"lineas":4}}""".formatted(gano, puntaje))));
    }

    private static void pasarUnMinuto(String partida) throws Exception {
        sinReglas("UPDATE game_sessions SET started_at = started_at - interval '61 seconds' WHERE id = ?::uuid RETURNING id",
                partida);
    }

    private ResultActions regalarCorazones(String clave) throws Exception {
        return api.perform(con(admin, conJson(post("/api/admin/wallet-adjustments"), """
                {"userId":"%s","currency":"HEARTS","delta":2,"gameCode":"%s","note":"Regalo","requestKey":"%s"}"""
                .formatted(ana.usuario(), codigo, clave))));
    }

    private ResultActions anular(String partida) throws Exception {
        return api.perform(con(admin, conJson(post("/api/admin/games/sessions/{id}/void", partida), "{\"note\":\"Trampa\"}")));
    }

    private String juego(boolean encendido, Long version) {
        return """
                {"code":"%s","name":"Juego de prueba","sortOrder":99,"active":%s,"dailyHearts":3,"rankingTopN":3,
                 "rankingRewardQuantity":1,"rankingRewardTc":0,"version":%s}""".formatted(codigo, encendido, version);
    }

    private ResultActions niveles(String facil, String medio, long version) throws Exception {
        return api.perform(con(admin, conJson(put("/api/admin/games/{codigo}/levels", codigo), """
                {"levels":[%s,%s,%s]}""".formatted(nivel("EASY", 60, facil, version), nivel("MEDIUM", 90, medio, version),
                        nivel("HARD", 120, "0.03", version)))));
    }

    private static String nivel(String nivel, int segundos, String premio, long version) {
        return """
                {"level":"%s","roundSeconds":%d,"roundHearts":3,"minSeconds":10,"goalScore":50,"maxScore":10000,
                 "maxScorePerSecond":100,"rewardTc":%s,"winsToLevelUp":10,"bonusQuantity":1,"bonusMaxPerWeek":1,
                 "difficulty":{"velocidad":1.5},"version":%d}""".formatted(nivel, segundos, premio, version);
    }
}
