package ec.amaicoin.economy;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.StoreTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** RF-MON-10: el código de quien invitó se ingresa una vez, y la primera compra del invitado premia a los dos. */
class ReferralTest extends StoreTest {

    @Test
    void laPrimeraCompraDelInvitadoPremiaALosDos() throws Exception {
        Dispositivo eva = clienteConMonedas("1");
        Dispositivo ana = clienteConMonedas("1");
        String codigo = valor(referidos(eva).andReturn().getResponse(), "referralCode");
        referidos(ana).andExpect(jsonPath("$.enabled").value(true)).andExpect(jsonPath("$.enterCodeUntil").isNotEmpty())
                .andExpect(jsonPath("$.invitedBy").isEmpty()).andExpect(jsonPath("$.bonusTc").value(0.5));
        ingresar(ana, "NOEXISTE").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP014"));
        ingresar(eva, codigo).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP014"));
        ingresar(ana, codigo.toLowerCase()).andExpect(status().isOk()).andExpect(jsonPath("$.invitedBy").isNotEmpty())
                .andExpect(jsonPath("$.enterCodeUntil").isEmpty());
        ingresar(ana, codigo).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP014"));

        // 3 aguas son 2,25 dólares: más que la compra mínima.
        Tienda tienda = tiendaAbierta(10);
        String pedido = pedirEnEfectivo(ana, tienda, 3);
        Dispositivo vendedor = nuevoVendedor(tienda.carrito());
        api.perform(con(vendedor, conJson(post("/api/vendor/cash-sessions"),
                "{\"scheduleId\":\"" + tienda.turno() + "\",\"openingAmount\":0}"))).andExpect(status().isCreated());
        api.perform(con(vendedor, conJson(post("/api/vendor/orders/{id}/dispatch", pedido), "{}")))
                .andExpect(status().isOk());

        referidos(ana).andExpect(jsonPath("$.welcomeBonusPaid").value(true)).andExpect(jsonPath("$.totalEarnedTc").value(0.5))
                .andExpect(jsonPath("$.rewardsThisMonth").value(0));
        referidos(eva).andExpect(jsonPath("$.rewardsThisMonth").value(1)).andExpect(jsonPath("$.totalEarnedTc").value(0.5))
                .andExpect(jsonPath("$.enterCodeUntil").isNotEmpty());
    }

    private ResultActions referidos(Dispositivo quien) throws Exception {
        return api.perform(con(quien, get("/api/student/referral"))).andExpect(status().isOk());
    }

    private ResultActions ingresar(Dispositivo quien, String codigo) throws Exception {
        return api.perform(con(quien, conJson(put("/api/student/referral/referrer"), "{\"code\":\"" + codigo + "\"}")));
    }
}
