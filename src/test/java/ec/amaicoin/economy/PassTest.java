package ec.amaicoin.economy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.jobs.PassJobs;
import ec.amaicoin.support.StoreTest;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** RF-PAS-01 y RF-MON-09: preparar una temporada del Pase, jugarla, comprarla y que siga la siguiente. */
class PassTest extends StoreTest {

    @Autowired
    private PassJobs tareas;

    private Dispositivo admin;
    private Dispositivo ana;
    private LocalDate hoy;

    /** Con el reglamento publicado: sin él, la base no deja darle fecha a una temporada. */
    @BeforeEach
    void preparar() throws Exception {
        admin = administrador();
        ana = clienteConMonedas("10");
        hoy = LocalDate.parse(consultaComoPropietario("SELECT fn_local_today()"));
    }

    /** Las demás pruebas usan la misma base y no esperan una temporada en curso. */
    @AfterEach
    void quitarTemporadas() throws Exception {
        sinReglas("WITH quitadas AS (UPDATE pass_seasons SET starts_on = NULL, ends_on = NULL"
                + " WHERE starts_on IS NOT NULL RETURNING id) SELECT count(*) FROM quitadas");
    }

    @Test
    void completarUnNivelEntregaElPremioGratuitoYElComprado() throws Exception {
        api.perform(con(ana, get("/api/student/pass"))).andExpect(status().isNoContent());
        String temporada = nuevaTemporada();
        String gorra = consultaComoPropietario("SELECT product_id FROM pass_rewards WHERE track = 'PREMIUM' AND level = 1"
                + " AND season_id = '" + temporada + "'");
        nivel(temporada, 1, """
                {"missionsRequired":1,"missions":[{"title":"Juega 3 rondas","kind":"PLAY_GAMES","target":3},
                 {"title":"Compra 1 producto","kind":"BUY_PRODUCTS","target":1}],
                 "free":{"quantity":1,"storeCoin":0.05},"premium":{"productId":"%s","quantity":1}}""".formatted(gorra))
                .andExpect(status().isOk()).andExpect(jsonPath("$.levels[0].data.missions.length()").value(2));
        api.perform(con(ana, get("/api/student/pass"))).andExpect(status().isNoContent());     // es un borrador
        fechas(temporada, hoy, null).andExpect(status().isOk()).andExpect(jsonPath("$.season.status").value("CURRENT"));

        pase(ana).andExpect(jsonPath("$.level").value(0)).andExpect(jsonPath("$.premium").value(false))
                .andExpect(jsonPath("$.onSale").value(true)).andExpect(jsonPath("$.levels.length()").value(10))
                .andExpect(jsonPath("$.levels[0].missions[1].available").value(true))
                .andExpect(jsonPath("$.levels[0].premium.granted").value(false));
        String producto = consultaComoPropietario("SELECT id FROM products WHERE type = 'PASS' AND is_active");
        api.perform(con(ana, conJson(post("/api/student/orders"), """
                {"paymentMethod":"STORE_COIN","requestKey":"%s","items":[{"productId":"%s","quantity":1,"unitCoins":%s}]}"""
                .formatted(UUID.randomUUID(), producto,
                        consultaComoPropietario("SELECT fn_line_unit_coins('" + producto + "')")))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("DELIVERED"));
        pase(ana).andExpect(jsonPath("$.premium").value(true));

        Tienda tienda = tiendaAbierta(5);
        entregarEnElCarrito(tienda, pedirEnEfectivo(ana, tienda, 1));
        pase(ana).andExpect(jsonPath("$.level").value(1)).andExpect(jsonPath("$.levels[0].completed").value(true))
                .andExpect(jsonPath("$.levels[0].free.granted").value(true))
                .andExpect(jsonPath("$.levels[0].premium.granted").value(true));
        api.perform(con(admin, get("/api/admin/pass-seasons/{id}/progress", temporada))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].reached").value(1)).andExpect(jsonPath("$[0].reachedPremium").value(1))
                .andExpect(jsonPath("$[1].reached").value(0));

        regalar(ana).andExpect(status().isOk()).andExpect(jsonPath("$.granted").value(false));
        Dispositivo eva = nuevoEstudiante();
        regalar(eva).andExpect(status().isOk()).andExpect(jsonPath("$.granted").value(true));
        pase(eva).andExpect(jsonPath("$.premium").value(true));
    }

    @Test
    void empezadaLaTemporadaSoloSeHaceMasFacil() throws Exception {
        String temporada = nuevaTemporada();
        String original = nivelActual(temporada, 2, "target");
        fechas(temporada, hoy, null).andExpect(status().isOk());
        nivel(temporada, 1, nivelActual(temporada, 1, "1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.levels[0].data.missionsRequired").value(1))
                .andExpect(jsonPath("$.levels[0].data.missions[0].target").value(1));
        nivel(temporada, 1, nivelActual(temporada, 1, "50")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AP002"));
        nivel(temporada, 2, original.replaceFirst("\"free\" *: *\\{.*?\\}", "\"free\":null")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AP002"));
        fechas(temporada, null, null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP002"));
        fechas(temporada, hoy, hoy.plusMonths(6)).andExpect(status().isOk());
        api.perform(con(admin, delete("/api/admin/pass-seasons/{id}", temporada))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AP002"));
    }

    @Test
    void unaTemporadaIncompletaNoSePrograma() throws Exception {
        String borrador = nuevaTemporada();
        String sinPremio = nivelActual(borrador, 5, "target").replaceFirst("\"premium\" *: *\\{.*?\\}", "\"premium\":null");
        nivel(borrador, 5, sinPremio).andExpect(status().isOk()).andExpect(jsonPath("$.levels[4].data.premium").isEmpty());
        fechas(borrador, hoy, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP016"));
        nivel(borrador, 11, sinPremio).andExpect(status().isNotFound());
        api.perform(con(admin, conJson(put("/api/admin/pass-seasons/{id}", borrador), "{\"name\":\"Prueba\"}")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.season.name").value("Prueba"))
                .andExpect(jsonPath("$.season.status").value("DRAFT"));
        api.perform(con(admin, delete("/api/admin/pass-seasons/{id}", borrador))).andExpect(status().isNoContent());
        api.perform(con(admin, get("/api/admin/pass-seasons/{id}", borrador))).andExpect(status().isNotFound());

        // Con fecha, tampoco puede quedar incompleta, ni cruzarse con otra.
        String programada = nuevaTemporada();
        fechas(programada, hoy.plusDays(5), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.season.status").value("SCHEDULED"));
        nivel(programada, 5, nivelActual(programada, 5, "target").replaceFirst("\"premium\" *: *\\{.*?\\}", "\"premium\":null"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP016"));
        fechas(nuevaTemporada(), hoy, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP016"));
        fechas(programada, null, null).andExpect(status().isOk()).andExpect(jsonPath("$.season.status").value("DRAFT"));
        api.perform(con(ana, get("/api/admin/pass-seasons"))).andExpect(status().isForbidden());
    }

    @Test
    void laSiguienteTemporadaSeProgramaSola() throws Exception {
        String temporada = nuevaTemporada();
        fechas(temporada, hoy, null).andExpect(status().isOk());
        tareas.rollSeason();
        assertThat(programadas()).isEqualTo("0");

        sinReglas("UPDATE pass_seasons SET ends_on = fn_local_today() + 10 WHERE id = ?::uuid RETURNING id", temporada);
        pase(ana).andExpect(jsonPath("$.onSale").value(false)).andExpect(jsonPath("$.daysLeft").value(11));
        tareas.rollSeason();
        tareas.rollSeason();
        assertThat(programadas()).isEqualTo("1");
        api.perform(con(admin, get("/api/admin/pass-seasons"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("SCHEDULED"))
                .andExpect(jsonPath("$[0].startsOn").value(hoy.plusDays(11).toString()));
    }

    private String nuevaTemporada() throws Exception {
        return valor(api.perform(con(admin, conJson(post("/api/admin/pass-seasons"), "{}"))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.season.status").value("DRAFT")).andExpect(jsonPath("$.levels.length()").value(10))
                .andReturn().getResponse(), "id");
    }

    private ResultActions fechas(String temporada, LocalDate inicio, LocalDate fin) throws Exception {
        return api.perform(con(admin, conJson(put("/api/admin/pass-seasons/{id}/schedule", temporada),
                "{\"startsOn\":" + texto(inicio) + ",\"endsOn\":" + texto(fin) + "}")));
    }

    private static String texto(LocalDate dia) {
        return dia == null ? "null" : "\"" + dia + "\"";
    }

    private ResultActions nivel(String temporada, int nivel, String datos) throws Exception {
        return api.perform(con(admin, conJson(put("/api/admin/pass-seasons/{id}/levels/{nivel}", temporada, nivel), datos)));
    }

    /** El nivel como lo edita el administrador, con una sola misión exigida y esa meta en todas. */
    private static String nivelActual(String temporada, int nivel, String meta) throws Exception {
        String premio = "(SELECT json_build_object('productId', product_id, 'quantity', quantity, 'storeCoin', store_coin)"
                + " FROM pass_rewards WHERE season_id = m.season_id AND level = m.level AND track = '%s')";
        return consultaComoPropietario("SELECT json_build_object('missionsRequired', 1, 'missions', json_agg("
                + "json_build_object('id', id, 'title', title, 'kind', kind, 'target', " + meta + ", 'gameCode', game_code,"
                + " 'gameLevel', game_level, 'productId', product_id, 'minOrderUsd', min_order_usd) ORDER BY sort_order),"
                + " 'free', " + premio.formatted("FREE") + ", 'premium', " + premio.formatted("PREMIUM") + ")"
                + " FROM pass_missions m WHERE season_id = '" + temporada + "' AND level = " + nivel
                + " GROUP BY season_id, level");
    }

    private ResultActions pase(Dispositivo quien) throws Exception {
        return api.perform(con(quien, get("/api/student/pass"))).andExpect(status().isOk());
    }

    private ResultActions regalar(Dispositivo aQuien) throws Exception {
        return api.perform(con(admin, conJson(post("/api/admin/pass-seasons/gifts"),
                "{\"userId\":\"" + aQuien.usuario() + "\",\"note\":\"Concurso\"}")));
    }

    private static String programadas() throws Exception {
        return consultaComoPropietario("SELECT count(*) FROM pass_seasons WHERE starts_on > fn_local_today()");
    }
}
