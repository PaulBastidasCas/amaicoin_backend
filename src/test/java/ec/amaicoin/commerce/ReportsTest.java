package ec.amaicoin.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.StoreTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** RF-FIN-01, RF-FIN-02 y RF-MON-08: lo que el administrador ve de un día de ventas. */
class ReportsTest extends StoreTest {

    @Test
    void unaEntregaYUnaVentaDirectaLleganALosReportes() throws Exception {
        Tienda tienda = tiendaAbierta(10);
        Dispositivo vendedor = nuevoVendedor(tienda.carrito());
        Dispositivo ana = clienteNuevo();
        String pedido = pedirEnEfectivo(ana, tienda, 2);
        String caja = valor(api.perform(con(vendedor, conJson(post("/api/vendor/cash-sessions"),
                        "{\"scheduleId\":\"" + tienda.turno() + "\",\"openingAmount\":0}")))
                .andExpect(status().isCreated()).andReturn().getResponse(), "id");
        api.perform(con(vendedor, conJson(post("/api/vendor/orders/{id}/dispatch", pedido), "{}"))).andExpect(status().isOk());
        api.perform(con(vendedor, conJson(post("/api/vendor/direct-sales"), """
                {"cashSessionId":"%s","requestKey":"%s","items":[{"productId":"%s","quantity":3}]}"""
                .formatted(caja, UUID.randomUUID(), tienda.producto())))).andExpect(status().isCreated());

        ver("sales/revenue").andExpect(jsonPath("$[?(@.cartId == '" + tienda.carrito() + "')].realRevenue").value(hasItem(1.5)));
        ver("sales/products").andExpect(jsonPath("$[?(@.appUnits == 2 && @.directUnits == 3)].revenueUsd").value(hasItem(3.75)));
        ver("sales/orders?size=100")
                .andExpect(jsonPath("$.items[?(@.orderId == '" + pedido + "')].itemsDetail").value(hasItem("2x Agua")))
                .andExpect(jsonPath("$.items[?(@.orderId == '" + pedido + "')].hasReceipt").value(hasItem(false)));
        String codigo = consultaComoPropietario("SELECT order_code FROM orders WHERE id = '" + pedido + "'");
        ver("sales/orders/by-code/" + codigo.toLowerCase()).andExpect(jsonPath("$.orderId").value(pedido));
        api.perform(con(administrador(), get("/api/admin/reports/sales/orders/by-code/ORD-0"))).andExpect(status().isNotFound());
        ver("sales/orders?customerId=" + ana.usuario()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].orderCode").value(codigo));
        ver("sales/orders?customerId=" + vendedor.usuario()).andExpect(jsonPath("$.items").isEmpty());
        ver("sales/orders/" + pedido + "/history").andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].toStatus").value("PENDING_CASH"))
                .andExpect(jsonPath("$[1].toStatus").value("DELIVERED"))
                .andExpect(jsonPath("$[1].changedByName").isNotEmpty());
        ver("money/flow").andExpect(jsonPath("$[?(@.concept == 'VENTA_BIENES' && @.method == 'CASH')]").isNotEmpty());
        assertThat(ver("money/mismatches").andReturn().getResponse().getContentAsString())
                .doesNotContain(tienda.carrito().toString());
    }

    @Test
    void lasFechasAcotanCadaReporte() throws Exception {
        for (String reporte : new String[] {"sales/revenue", "money/flow"}) {
            ver(reporte + "?from=2020-01-01&to=2020-01-31").andExpect(jsonPath("$.length()").value(0));
        }
        ver("sales/orders?from=2020-01-01&to=2020-01-31").andExpect(jsonPath("$.items.length()").value(0));
        api.perform(con(administrador(), get("/api/admin/reports/money/flow?from=2020-01-01")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_RANGE"));
    }

    @Test
    void loQueSeDebeEnMonedasSoloLoVeElAdministrador() throws Exception {
        ver("money/liability").andExpect(jsonPath("$.storeCoin").isNumber()).andExpect(jsonPath("$.usd").isNumber());
        api.perform(con(nuevoEstudiante(), get("/api/admin/reports/money/liability"))).andExpect(status().isForbidden());
    }

    private ResultActions ver(String reporte) throws Exception {
        return api.perform(con(administrador(), get("/api/admin/reports/" + reporte))).andExpect(status().isOk());
    }
}
