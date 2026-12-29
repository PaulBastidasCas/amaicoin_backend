package ec.amaicoin.economy;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.StoreTest;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** RF-MON-04 y CP-48: crear una promoción, comprarla dentro de su cupo y apagarla. */
class PromotionTest extends StoreTest {

    private final String codigo = "PROMO-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

    @Test
    void sePagaConMonedasYRespetaElCupo() throws Exception {
        Tienda tienda = nuevaTienda(10);
        Dispositivo admin = administrador();
        OffsetDateTime ahora = OffsetDateTime.now();
        crear(admin, ahora, ahora.minusDays(1)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_TIMES"));
        String promocion = valor(crear(admin, ahora.minusHours(1), ahora.plusDays(1)).andExpect(status().isCreated())
                .andReturn().getResponse(), "id");
        crear(admin, ahora, ahora.plusDays(1)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Ya hay una promoción con ese código"));
        precio(admin, promocion, tienda, "0").andExpect(status().isBadRequest());
        precio(admin, promocion, tienda, "0.50").andExpect(status().isNoContent());
        precio(admin, promocion, tienda, "0.25").andExpect(status().isNoContent());

        Dispositivo ana = clienteConMonedas("5");
        String suProducto = "$[?(@.id == '" + promocion + "')].products[0]";
        String suPromocion = "$[?(@.id == '" + promocion + "')]";
        vigentes(ana).andExpect(jsonPath(suPromocion + ".imageUrl").value(hasItem("https://example.com/promo.png")))
                .andExpect(jsonPath(suProducto + ".imageUrl").value(hasItem(nullValue())));     // el agua no tiene foto
        vigentes(ana).andExpect(jsonPath(suProducto + ".coinPrice").value(hasItem(0.25)))
                .andExpect(jsonPath(suProducto + ".unitsLeftForUser").value(hasItem(2)));
        pedir(ana, tienda, promocion, 3).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP014"));
        pedir(ana, tienda, promocion, 2).andExpect(status().isCreated());
        vigentes(ana).andExpect(jsonPath(suProducto + ".unitsLeftForUser").value(hasItem(0)));
        api.perform(con(ana, get("/api/student/wallet"))).andExpect(jsonPath("$.balance").value(4.5));
        api.perform(con(admin, get("/api/admin/promotions/{id}/products", promocion))).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].unitsSold").value(2));

        api.perform(con(admin, conJson(put("/api/admin/promotions/{id}", promocion),
                        datos(ahora.minusHours(1), ahora.plusDays(1), false))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false)).andExpect(jsonPath("$.version").value(1));
        api.perform(con(admin, conJson(put("/api/admin/promotions/{id}", promocion),
                        datos(ahora.minusHours(1), ahora.plusDays(1), true).replace("}", ",\"version\":0}"))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
        vigentes(ana).andExpect(jsonPath("$[?(@.id == '" + promocion + "')]").isEmpty());
        crear(ana, ahora, ahora.plusDays(1)).andExpect(status().isForbidden());
    }

    private ResultActions vigentes(Dispositivo quien) throws Exception {
        return api.perform(con(quien, get("/api/student/promotions"))).andExpect(status().isOk());
    }

    private ResultActions crear(Dispositivo quien, OffsetDateTime inicio, OffsetDateTime fin) throws Exception {
        return api.perform(con(quien, conJson(post("/api/admin/promotions"), datos(inicio, fin, true))));
    }

    private String datos(OffsetDateTime inicio, OffsetDateTime fin, boolean activa) {
        return """
                {"code":"%s","name":"Agua al 2x1","imageUrl":"https://example.com/promo.png",\
                "startsAt":"%s","endsAt":"%s","membersOnly":false,"active":%s}"""
                .formatted(codigo, inicio, fin, activa);
    }

    private ResultActions precio(Dispositivo quien, String promocion, Tienda tienda, String monedas) throws Exception {
        return api.perform(con(quien, conJson(put("/api/admin/promotions/{id}/products/{producto}", promocion,
                tienda.producto()), "{\"coinPrice\":%s,\"maxUnitsPerUser\":2}".formatted(monedas))));
    }

    private ResultActions pedir(Dispositivo quien, Tienda tienda, String promocion, int cantidad) throws Exception {
        return api.perform(con(quien, conJson(post("/api/student/orders"), """
                {"paymentMethod":"STORE_COIN","requestKey":"%s","scheduleId":"%s","serviceDate":"%s",
                 "items":[{"productId":"%s","promotionId":"%s","quantity":%d,"unitCoins":0.25}]}"""
                .formatted(UUID.randomUUID(), tienda.turno(), tienda.dia(), tienda.producto(), promocion, cantidad))));
    }
}
