package ec.amaicoin.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.StoreTest;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** RF-DSP-01 y RF-TUR-02: el vendedor abre la caja, entrega, vende sin la app y cierra. */
class CartOperationTest extends StoreTest {

    private Tienda tienda;
    private Dispositivo vendedor;

    @BeforeEach
    void preparar() throws Exception {
        tienda = tiendaAbierta(10);
        vendedor = nuevoVendedor(tienda.carrito());
    }

    @Test
    void paraCobrarEnEfectivoHayQueAbrirLaCaja() throws Exception {
        String pedido = pedirEnEfectivo(clienteNuevo(), tienda, 2);
        String codigo = consultaComoPropietario("SELECT pickup_code FROM orders WHERE id = '" + pedido + "'");
        api.perform(con(vendedor, get("/api/vendor/cash-sessions/turns"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].scheduleId").value(tienda.turno().toString()))
                .andExpect(jsonPath("$[0].cashSessionId").isEmpty());
        String panel = panel(vendedor).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].amountToCollect").value(1.5))
                .andExpect(jsonPath("$.items[0].itemsSummary").value("2x Agua"))
                .andReturn().getResponse().getContentAsString();
        assertThat(panel).doesNotContain(codigo);
        buscar(vendedor, codigo).andExpect(status().isOk()).andExpect(jsonPath("$[0].orderId").value(pedido));

        entregar(vendedor, pedido).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP012"));
        abrirCaja();
        entregar(vendedor, pedido).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DELIVERED"));
        entregar(vendedor, pedido).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP001"));
        panel(vendedor).andExpect(jsonPath("$.items.length()").value(0));
        api.perform(con(vendedor, get("/api/vendor/cash-sessions"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].open").value(true))
                .andExpect(jsonPath("$.items[0].expectedAmount").value(11.5));
    }

    /** RF-DSP-01.11: lo pagado no se entrega sin el código del cliente; un administrador sí puede, y queda anotado. */
    @Test
    void loYaPagadoSeEntregaSoloConElCodigo() throws Exception {
        String pedido = pagarConMonedas();
        String codigo = consultaComoPropietario("SELECT pickup_code FROM orders WHERE id = '" + pedido + "'");
        entregar(vendedor, pedido).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP007"))
                .andExpect(jsonPath("$.detail").value("Ya está pagado: pide al cliente su QR o su código secreto"));
        entregarConCodigo(pedido, "ZZZZZZ").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP007"));
        entregarConCodigo(pedido, codigo).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DELIVERED"));

        String perdido = pagarConMonedas();
        entregar(administrador(), perdido).andExpect(status().isOk());
        assertThat(consultaComoPropietario("SELECT count(*) FROM audit_log a JOIN orders o ON o.order_code = a.detail ->> 'order_code'"
                + " WHERE a.action = 'DISPATCHED_WITHOUT_CODE' AND o.id = '" + perdido + "'")).isEqualTo("1");
    }

    @Test
    void elVendedorDeOtroCarritoNoVeNiEntregaNada() throws Exception {
        String pedido = pedirEnEfectivo(clienteNuevo(), tienda, 1);
        String caja = abrirCaja();
        Dispositivo ajeno = nuevoVendedor(tiendaAbierta(1).carrito());
        String codigo = consultaComoPropietario("SELECT pickup_code FROM orders WHERE id = '" + pedido + "'");
        panel(ajeno).andExpect(jsonPath("$.items.length()").value(0));
        buscar(ajeno, codigo).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        entregar(ajeno, pedido).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AP010"));
        api.perform(con(ajeno, get("/api/vendor/cash-sessions/{id}", caja))).andExpect(status().isNotFound());
        api.perform(con(ajeno, get("/api/vendor/direct-sales/products").param("cashSessionId", caja)))
                .andExpect(jsonPath("$.length()").value(0));
        vender(ajeno, caja, 1, UUID.randomUUID().toString()).andExpect(status().isForbidden());
        api.perform(con(clienteNuevo(), get("/api/vendor/orders"))).andExpect(status().isForbidden());
    }

    @Test
    void elVendedorAnulaSoloConSusMotivos() throws Exception {
        String pedido = pedirEnEfectivo(clienteNuevo(), tienda, 1);
        anular(pedido, "ADMIN").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AP010"));
        anular(pedido, "OUT_OF_STOCK").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void loVendidoSinLaAppBajaElStockYCuadraLaCaja() throws Exception {
        String caja = abrirCaja();
        String clave = UUID.randomUUID().toString();
        vender(vendedor, caja, 3, clave).andExpect(status().isCreated())
                .andExpect(jsonPath("$[0].productName").value("Agua")).andExpect(jsonPath("$[0].lineTotal").value(2.25));
        vender(vendedor, caja, 3, clave).andExpect(status().isCreated());
        api.perform(con(vendedor, get("/api/vendor/direct-sales/products").param("cashSessionId", caja)))
                .andExpect(jsonPath("$[0].stock").value(7));
        vender(vendedor, caja, 8, UUID.randomUUID().toString()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AP008"));

        String equivocada = valor(vender(vendedor, caja, 1, UUID.randomUUID().toString()).andReturn().getResponse(), "id");
        anularVenta(equivocada).andExpect(status().isNoContent());
        anularVenta(equivocada).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP001"));
        api.perform(con(vendedor, get("/api/vendor/direct-sales").param("cashSessionId", caja)))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].voidNote").value("Me equivoqué"));

        // Antes de que termine el turno, solo cierra el administrador.
        cerrar(vendedor, caja, "12.25", null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP012"));
        Dispositivo admin = administrador();
        cerrar(admin, caja, "12.00", null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP013"));
        cerrar(admin, caja, "12.00", "Faltan 25 centavos").andExpect(status().isOk())
                .andExpect(jsonPath("$.open").value(false))
                .andExpect(jsonPath("$.directSalesAmount").value(2.25))
                .andExpect(jsonPath("$.difference").value(-0.25));
        vender(vendedor, caja, 1, UUID.randomUUID().toString()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AP001"));
    }

    private String abrirCaja() throws Exception {
        String datos = "{\"scheduleId\":\"%s\",\"openingAmount\":10}".formatted(tienda.turno());
        String caja = valor(api.perform(con(vendedor, conJson(post("/api/vendor/cash-sessions"), datos)))
                .andExpect(status().isCreated()).andReturn().getResponse(), "id");
        api.perform(con(vendedor, conJson(post("/api/vendor/cash-sessions"), datos))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AP001"));
        return caja;
    }

    private ResultActions panel(Dispositivo quien) throws Exception {
        return api.perform(con(quien, get("/api/vendor/orders"))).andExpect(status().isOk());
    }

    private ResultActions buscar(Dispositivo quien, String codigo) throws Exception {
        return api.perform(con(quien, conJson(post("/api/vendor/orders/search"), "{\"code\":\"" + codigo + "\"}")));
    }

    private ResultActions entregar(Dispositivo quien, String pedido) throws Exception {
        return api.perform(con(quien, conJson(post("/api/vendor/orders/{id}/dispatch", pedido), "{}")));
    }

    private ResultActions entregarConCodigo(String pedido, String codigo) throws Exception {
        return api.perform(con(vendedor, conJson(post("/api/vendor/orders/{id}/dispatch", pedido),
                "{\"code\":\"" + codigo + "\"}")));
    }

    /** Un agua que un estudiante ya pagó con TiendaCoin. Devuelve el id del pedido. */
    private String pagarConMonedas() throws Exception {
        String pedido = pedidoDeAgua(tienda, "STORE_COIN", 1, UUID.randomUUID().toString())
                .replace("\"unitPrice\":0.75", "\"unitCoins\":0.681818");
        return valor(api.perform(con(clienteConMonedas("1"), conJson(post("/api/student/orders"), pedido)))
                .andExpect(status().isCreated()).andReturn().getResponse(), "id");
    }

    private ResultActions anular(String pedido, String motivo) throws Exception {
        return api.perform(con(vendedor, conJson(post("/api/vendor/orders/{id}/cancel", pedido),
                "{\"reason\":\"" + motivo + "\"}")));
    }

    private ResultActions vender(Dispositivo quien, String caja, int cantidad, String clave) throws Exception {
        return api.perform(con(quien, conJson(post("/api/vendor/direct-sales"), """
                {"cashSessionId":"%s","requestKey":"%s","items":[{"productId":"%s","quantity":%d}]}"""
                .formatted(caja, clave, tienda.producto(), cantidad))));
    }

    private ResultActions anularVenta(String venta) throws Exception {
        return api.perform(con(vendedor, conJson(post("/api/vendor/direct-sales/{id}/void", venta),
                "{\"note\":\"Me equivoqué\"}")));
    }

    private ResultActions cerrar(Dispositivo quien, String caja, String contado, String nota) throws Exception {
        return api.perform(con(quien, conJson(post("/api/vendor/cash-sessions/{id}/close", caja),
                "{\"countedAmount\":%s,\"unregisteredSales\":0,\"note\":%s}"
                        .formatted(contado, nota == null ? "null" : '"' + nota + '"'))));
    }
}
