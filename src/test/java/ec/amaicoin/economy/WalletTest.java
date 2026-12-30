package ec.amaicoin.economy;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.StoreTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** RF-MON-01, RF-MON-08.2 y RF-MON-03.9: el saldo, los ajustes del administrador y el pago que pide PIN. */
class WalletTest extends StoreTest {

    @Test
    void unPagoAltoPideElPinYQuedaEnElHistorial() throws Exception {
        Tienda tienda = nuevaTienda(20);                                // una persona lleva hasta el 60 %: 12
        Dispositivo ana = clienteConMonedas("10");
        billetera(ana).andExpect(jsonPath("$.balance").value(10.0))
                .andExpect(jsonPath("$.coinsExpireAt").isNotEmpty())
                .andExpect(jsonPath("$.termsAccepted").value(true))
                .andExpect(jsonPath("$.hasPin").value(false));

        // 8 aguas son 5,454544 TC: más de 5.
        String clave = UUID.randomUUID().toString();
        pagar(ana, tienda, clave).andExpect(status().isPreconditionRequired()).andExpect(jsonPath("$.code").value("AP018"));
        api.perform(con(ana, conJson(put("/api/account/pin"), "{\"pin\":\"4826\"}"))).andExpect(status().isNoContent());
        api.perform(con(ana, conJson(post("/api/account/pin/confirm"), "{\"pin\":\"4826\"}"))).andExpect(status().isOk());
        pagar(ana, tienda, clave).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("VERIFIED"));

        billetera(ana).andExpect(jsonPath("$.balance").value(4.545456));
        api.perform(con(ana, get("/api/student/wallet/history"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].reason").value("ORDER_PAYMENT"))
                .andExpect(jsonPath("$.items[0].amount").value(-5.454544))
                .andExpect(jsonPath("$.items[0].orderCode").isNotEmpty())
                .andExpect(jsonPath("$.items[1].reason").value("ADMIN_GRANT"));
    }

    /** El tope es de lo gastado en 24 horas: partir un pago en varios no evita el PIN. */
    @Test
    void variosPagosPequenosTambienPidenElPin() throws Exception {
        Tienda tienda = nuevaTienda(20);
        Dispositivo ana = clienteConMonedas("10");
        for (int i = 0; i < 2; i++) {
            pagar(ana, tienda, UUID.randomUUID().toString(), 3).andExpect(status().isCreated());
        }
        pagar(ana, tienda, UUID.randomUUID().toString(), 3).andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("AP018"));
        billetera(ana).andExpect(jsonPath("$.balance").value(5.909092));
    }

    @Test
    void unAjusteRepetidoSeAplicaUnaVezYElSaldoNuncaEsNegativo() throws Exception {
        Dispositivo admin = administrador();
        Dispositivo ana = nuevoEstudiante();
        String clave = UUID.randomUUID().toString();
        ajustar(admin, ana, "2.5", "ADMIN_GRANT", clave).andExpect(status().isOk())
                .andExpect(jsonPath("$.applied").value(true)).andExpect(jsonPath("$.balance").value(2.5));
        ajustar(admin, ana, "2.5", "ADMIN_GRANT", clave).andExpect(status().isOk())
                .andExpect(jsonPath("$.applied").value(false)).andExpect(jsonPath("$.balance").value(2.5));
        ajustar(admin, ana, "-1", "ADMIN_ADJUSTMENT", null).andExpect(jsonPath("$.balance").value(1.5));
        ajustar(admin, ana, "-9", "ADMIN_ADJUSTMENT", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AP006"));
        ajustar(admin, ana, "1", "GAME_REWARD", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AP013"));
        ajustar(ana, ana, "100", "ADMIN_GRANT", null).andExpect(status().isForbidden());
        api.perform(con(admin, get("/api/admin/coin-adjustments").param("userId", ana.usuario().toString())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2));
    }

    private ResultActions billetera(Dispositivo quien) throws Exception {
        return api.perform(con(quien, get("/api/student/wallet"))).andExpect(status().isOk());
    }

    private ResultActions pagar(Dispositivo quien, Tienda tienda, String clave) throws Exception {
        return pagar(quien, tienda, clave, 8);
    }

    private ResultActions pagar(Dispositivo quien, Tienda tienda, String clave, int cantidad) throws Exception {
        return api.perform(con(quien, conJson(post("/api/student/orders"), """
                {"paymentMethod":"STORE_COIN","requestKey":"%s","scheduleId":"%s","serviceDate":"%s",
                 "items":[{"productId":"%s","quantity":%d,"unitCoins":0.681818}]}"""
                .formatted(clave, tienda.turno(), tienda.dia(), tienda.producto(), cantidad))));
    }

    private ResultActions ajustar(Dispositivo quien, Dispositivo aQuien, String monto, String motivo, String clave)
            throws Exception {
        return api.perform(con(quien, conJson(post("/api/admin/coin-adjustments"), """
                {"userId":"%s","amount":%s,"reason":"%s","note":"Prueba","requestKey":"%s"}"""
                .formatted(aQuien.usuario(), monto, motivo, clave != null ? clave : UUID.randomUUID().toString()))));
    }
}
