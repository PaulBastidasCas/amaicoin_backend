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
        String codigo = codigoDe(pedido);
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

        entregarConCodigo(vendedor, pedido, codigo).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP012"));
        abrirCaja();
        entregar(vendedor, pedido).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP007"));
        entregarConCodigo(vendedor, pedido, codigo).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DELIVERED"));
        entregarConCodigo(vendedor, pedido, codigo).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP001"));
        panel(vendedor).andExpect(jsonPath("$.items.length()").value(0));
        api.perform(con(vendedor, get("/api/vendor/cash-sessions"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].open").value(true))
                .andExpect(jsonPath("$.items[0].expectedAmount").value(11.5));
    }

    /** RF-DSP-01.11: nada se entrega sin el código del cliente; un administrador sí puede, y queda anotado. */
    @Test
    void loYaPagadoSeEntregaSoloConElCodigo() throws Exception {
        String pedido = pagarConMonedas();
        String codigo = consultaComoPropietario("SELECT pickup_code FROM orders WHERE id = '" + pedido + "'");
        entregar(vendedor, pedido).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP007"))
                .andExpect(jsonPath("$.detail").value("Pide al cliente su QR o su código secreto"));
        entregarConCodigo(vendedor, pedido, "ZZZZZZ").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP007"));
        entregarConCodigo(vendedor, pedido, codigo).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DELIVERED"));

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

    /** RF-PED-03.12: podía cobrar un pedido, anularlo y quedarse con el dinero, y la caja cuadraba. */
    @Test
    void elVendedorNoAnula() throws Exception {
        String pedido = pedirEnEfectivo(clienteNuevo(), tienda, 1);
        anular(vendedor, pedido, "CUSTOMER_REQUEST").andExpect(status().isForbidden());
        api.perform(con(vendedor, conJson(post("/api/vendor/orders/{id}/cancel", pedido), "{\"reason\":\"CUSTOMER_REQUEST\"}")))
                .andExpect(status().isNotFound());
        api.perform(con(vendedor, post("/api/student/orders/{id}/cancel", pedido))).andExpect(status().isForbidden());
        assertThat(consultaComoPropietario("SELECT status FROM orders WHERE id = '" + pedido + "'")).isEqualTo("PENDING_CASH");
        anular(administrador(), pedido, "OUT_OF_STOCK").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    /** RF-TUR-02.10 y RF-TUR-02.11: una venta sin registrar deja la caja cuadrada, pero falta el producto. */
    @Test
    void alCerrarSeCuentanLosProductos() throws Exception {
        String caja = abrirCaja();
        pagarConMonedas();                              // sigue en el carrito: también se cuenta
        String lista = api.perform(con(vendedor, get("/api/vendor/cash-sessions/{id}/products-to-count", caja)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].productName").value("Agua"))
                .andReturn().getResponse().getContentAsString();
        assertThat(lista).doesNotContain("nits").doesNotContain("stock");       // no dice cuántas se esperan

        sinReglas("UPDATE cash_sessions SET service_date = service_date - 7 WHERE id = ?::uuid RETURNING id", caja);    // ya terminó
        cerrarContando(vendedor, caja, "10", "[]").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP013"))
                .andExpect(jsonPath("$.detail").value("Falta contar: Agua"));
        cerrarContando(vendedor, caja, "10", contadas(-1)).andExpect(status().isBadRequest());
        api.perform(con(vendedor, conJson(post("/api/vendor/cash-sessions/{id}/close", caja), "{\"countedAmount\":10}")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("products"));
        String cierre = cerrarContando(vendedor, caja, "10", contadas(7)).andExpect(status().isOk())
                .andExpect(jsonPath("$.open").value(false)).andExpect(jsonPath("$.difference").value(0))
                .andReturn().getResponse().getContentAsString();
        assertThat(cierre).doesNotContain("expectedUnits");

        String fila = "$.items[?(@.cashSessionId == '" + caja + "')].";
        api.perform(con(administrador(), get("/api/admin/reports/sales/stock-differences"))).andExpect(status().isOk())
                .andExpect(jsonPath(fila + "expectedUnits").value(10)).andExpect(jsonPath(fila + "countedUnits").value(7))
                .andExpect(jsonPath(fila + "difference").value(-3)).andExpect(jsonPath(fila + "differenceAmount").value(-2.25))
                .andExpect(jsonPath(fila + "stockNow").value(9)).andExpect(jsonPath(fila + "countedByName").isNotEmpty());
        api.perform(con(vendedor, get("/api/admin/reports/sales/stock-differences"))).andExpect(status().isForbidden());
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

    /** Un agua que un estudiante ya pagó con TiendaCoin. Devuelve el id del pedido. */
    private String pagarConMonedas() throws Exception {
        String pedido = pedidoDeAgua(tienda, "STORE_COIN", 1, UUID.randomUUID().toString())
                .replace("\"unitPrice\":0.75", "\"unitCoins\":0.681818");
        return valor(api.perform(con(clienteConMonedas("1"), conJson(post("/api/student/orders"), pedido)))
                .andExpect(status().isCreated()).andReturn().getResponse(), "id");
    }

    private ResultActions anular(Dispositivo quien, String pedido, String motivo) throws Exception {
        return api.perform(con(quien, conJson(post("/api/admin/orders/{id}/cancel", pedido),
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

    /** Quedan 7 aguas: las 10 de la tienda menos las 3 que se vendieron. */
    private ResultActions cerrar(Dispositivo quien, String caja, String contado, String nota) throws Exception {
        return api.perform(con(quien, conJson(post("/api/vendor/cash-sessions/{id}/close", caja),
                "{\"countedAmount\":%s,\"products\":%s,\"note\":%s}"
                        .formatted(contado, contadas(7), nota == null ? "null" : '"' + nota + '"'))));
    }

    private ResultActions cerrarContando(Dispositivo quien, String caja, String contado, String productos) throws Exception {
        return api.perform(con(quien, conJson(post("/api/vendor/cash-sessions/{id}/close", caja),
                "{\"countedAmount\":%s,\"products\":%s}".formatted(contado, productos))));
    }

    private String contadas(int aguas) {
        return "[{\"productId\":\"%s\",\"units\":%d}]".formatted(tienda.producto(), aguas);
    }
}
