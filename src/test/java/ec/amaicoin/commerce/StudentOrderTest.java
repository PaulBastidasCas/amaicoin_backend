package ec.amaicoin.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.StoreTest;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

/** RF-CAT-01, RF-CAT-02 y RF-PED-01: ver qué hay, pedir, cambiar y anular. */
class StudentOrderTest extends StoreTest {

    private Tienda tienda;
    private Dispositivo ana;

    @BeforeEach
    void preparar() throws Exception {
        tienda = nuevaTienda(5);
        ana = nuevoEstudiante();
    }

    @Test
    void sinCuentaSeVenLasEscuelasSusTurnosYElCatalogo() throws Exception {
        api.perform(get("/api/public/locations")).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(hasItem(tienda.escuela().toString())));
        api.perform(get("/api/public/locations/{id}/turns", tienda.escuela())).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].scheduleId").value(tienda.turno().toString()))
                .andExpect(jsonPath("$[0].serviceDate").value(tienda.dia().toString()))
                .andExpect(jsonPath("$[0].startTime").value(startsWith("08:00")))
                .andExpect(jsonPath("$[0].cashPickupUntil").isNotEmpty())
                .andExpect(jsonPath("$[0].ordersOpenAt").isNotEmpty())
                .andExpect(jsonPath("$[0].paidPickupUntil").isNotEmpty());
        catalogo().andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].productName").value("Agua"))
                .andExpect(jsonPath("$[0].price").value(0.75))
                .andExpect(jsonPath("$[0].availableStock").value(5))
                .andExpect(jsonPath("$[0].reservableUnits").value(2));               // un invitado, el 30 %
        api.perform(get("/api/student/digital-catalog")).andExpect(status().isUnauthorized());
    }

    @Test
    void sinMarcarLaCasillaNoSePide() throws Exception {
        pedir(ana, "CASH", 1, "0.75").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AP017"));
        api.perform(con(ana, get("/api/student/consents"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("DECLARACION_EDAD"))
                .andExpect(jsonPath("$[0].acceptedAt").isEmpty());
        marcarCasilla(ana);
        api.perform(con(ana, get("/api/student/consents"))).andExpect(jsonPath("$[0].acceptedAt").isNotEmpty());
        pedir(ana, "CASH", 1, "0.75").andExpect(status().isCreated());
    }

    @Test
    void unPedidoReservaElStockYRepetirloDevuelveElMismo() throws Exception {
        marcarCasilla(ana);
        String clave = UUID.randomUUID().toString();
        MockHttpServletResponse creado = pedir(ana, "CASH", 2, "0.75", clave).andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderCode").value(startsWith("ORD-")))
                .andExpect(jsonPath("$.status").value("PENDING_CASH"))
                .andExpect(jsonPath("$.totalAmount").value(1.5))
                .andExpect(jsonPath("$.qrToken").isNotEmpty())
                .andExpect(jsonPath("$.pickup.locationName").value("Escuela de prueba"))
                .andExpect(jsonPath("$.pickup.slotName").value("Entrada"))
                .andExpect(jsonPath("$.items[0].productName").value("Agua"))
                .andExpect(jsonPath("$.items[0].quantity").value(2))
                .andReturn().getResponse();
        catalogo().andExpect(jsonPath("$[0].availableStock").value(3));

        pedir(ana, "CASH", 2, "0.75", clave).andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(valor(creado, "id")));
        catalogo().andExpect(jsonPath("$[0].availableStock").value(3));
        // La lista lee el pedido por otro camino: debe decir lo mismo.
        api.perform(con(ana, get("/api/student/orders"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(valor(creado, "id")))
                .andExpect(jsonPath("$.items[0].qrToken").value(valor(creado, "qrToken")))
                .andExpect(jsonPath("$.items[0].pickupCode").value(valor(creado, "pickupCode")))
                .andExpect(jsonPath("$.items[0].totalAmount").value(1.5))
                .andExpect(jsonPath("$.items[0].pickup.startTime").value(startsWith("08:00")))
                .andExpect(jsonPath("$.items[0].freeCancelUntil").isNotEmpty())
                .andExpect(jsonPath("$.items[0].receiptDueAt").isEmpty())
                .andExpect(jsonPath("$.items[0].items.length()").value(1))
                .andExpect(jsonPath("$.items[0].items[0].lineTotal").value(1.5))
                .andExpect(jsonPath("$.hasNext").value(false));
        api.perform(con(ana, get("/api/student/orders/{id}", valor(creado, "id")))).andExpect(status().isOk())
                .andExpect(jsonPath("$.pickup.startTime").value(startsWith("08:00")))
                .andExpect(jsonPath("$.freeCancelUntil").isNotEmpty()).andExpect(jsonPath("$.receiptDueAt").isEmpty())
                .andExpect(jsonPath("$.items[0].lineTotal").value(1.5));
    }

    /** RF-PAG-02.6: lo que se le dijo antes de confirmar es lo que rige después. */
    @Test
    void elPlazoQueSeMuestraAlPedirEsElDelPedido() throws Exception {
        marcarCasilla(ana);
        String mostrado = valor(api.perform(get("/api/public/locations/{id}/turns", tienda.escuela())).andReturn()
                .getResponse(), "cashPickupUntil");
        String delPedido = valor(pedir(ana, "CASH", 1, "0.75").andExpect(status().isCreated()).andReturn().getResponse(),
                "pickupUntil");
        assertThat(OffsetDateTime.parse(delPedido).toInstant()).isEqualTo(OffsetDateTime.parse(mostrado).toInstant());
    }

    @Test
    void siCambioElPrecioONoAlcanzaElStockNoSeCreaNada() throws Exception {
        marcarCasilla(ana);
        pedir(ana, "CASH", 1, "0.50").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP007"));
        pedir(ana, "CASH", 6, "0.75").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP008"));
        pedir(ana, "DEUNA", 6, "0.75").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP008"));
        pedir(ana, "CASH", 0, "0.75").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("items[0].quantity"));
        api.perform(con(ana, get("/api/student/orders"))).andExpect(jsonPath("$.items.length()").value(0));
        catalogo().andExpect(jsonPath("$[0].availableStock").value(5));
    }

    @Test
    void unPedidoPorCobrarSeCambiaYSeAnula() throws Exception {
        marcarCasilla(ana);
        String pedido = valor(pedir(ana, "CASH", 1, "0.75").andReturn().getResponse(), "id");
        String linea = "{\"productId\":\"%s\",\"quantity\":2,\"unitPrice\":0.75}".formatted(tienda.producto());
        api.perform(con(ana, conJson(post("/api/student/orders/{id}/items", pedido), linea))).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAmount").value(2.25))
                .andExpect(jsonPath("$.items.length()").value(2));

        String sobrante = consultaComoPropietario(
                "SELECT id FROM order_items WHERE order_id = '" + pedido + "' AND quantity = 1");
        api.perform(con(ana, delete("/api/student/orders/{id}/items/{linea}", UUID.randomUUID(), sobrante)))
                .andExpect(status().isNotFound());
        api.perform(con(ana, delete("/api/student/orders/{id}/items/{linea}", pedido, sobrante))).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAmount").value(1.5));

        api.perform(con(ana, post("/api/student/orders/{id}/cancel", pedido))).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("CUSTOMER_REQUEST"));
        api.perform(con(ana, post("/api/student/orders/{id}/cancel", pedido))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AP001"));
        catalogo().andExpect(jsonPath("$[0].availableStock").value(5));
    }

    /** RF-PED-01.23: de 5 lleva 3; los 2 que quedan son para otra persona. */
    @Test
    void unaPersonaNoSeLlevaTodo() throws Exception {
        marcarCasilla(ana);
        catalogoDe(ana).andExpect(jsonPath("$[0].reservableUnits").value(3));
        pedir(ana, "CASH", 4, "0.75").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP013"))
                .andExpect(jsonPath("$.detail").value("Puedes llevar hasta 3 de \"Agua\": el resto queda para los demás"));
        pedir(ana, "CASH", 3, "0.75").andExpect(status().isCreated());
        pedir(ana, "DEUNA", 1, "0.75").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP013"));
        catalogoDe(ana).andExpect(jsonPath("$[0].availableStock").value(2)).andExpect(jsonPath("$[0].reservableUnits").value(0));
        Dispositivo eva = clienteNuevo();
        pedir(eva, "CASH", 2, "0.75").andExpect(status().isCreated());
    }

    /** RF-PED-03.9: antes del turno no cuesta nada; con el turno empezado es como no retirarlo. */
    @Test
    void anularConElTurnoEmpezadoEsUnaFalta() throws Exception {
        marcarCasilla(ana);
        String manana = valor(pedir(ana, "CASH", 1, "0.75").andReturn().getResponse(), "id");
        api.perform(con(ana, post("/api/student/orders/{id}/cancel", manana))).andExpect(status().isOk());
        assertThat(faltas()).isEqualTo("0");

        Tienda hoy = tiendaAbierta(5);
        Dispositivo vendedor = nuevoVendedor(hoy.carrito());
        api.perform(con(vendedor, conJson(post("/api/vendor/cash-sessions"),
                "{\"scheduleId\":\"" + hoy.turno() + "\",\"openingAmount\":0}"))).andExpect(status().isCreated());
        String arrepentida = pedirEnEfectivo(ana, hoy, 1);
        api.perform(con(ana, get("/api/student/orders/{id}", arrepentida))).andExpect(jsonPath("$.freeCancelUntil").isNotEmpty());
        api.perform(con(ana, post("/api/student/orders/{id}/cancel", arrepentida))).andExpect(status().isOk());
        assertThat(faltas()).isEqualTo("0");

        String tarde = pedirEnEfectivo(ana, hoy, 1);
        envejecer(tarde, "free_cancel_until = now() - interval '1 second'");
        api.perform(con(ana, post("/api/student/orders/{id}/cancel", tarde))).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED")).andExpect(jsonPath("$.freeCancelUntil").isEmpty());
        assertThat(faltas()).isEqualTo("1");
    }

    /** RF-PED-03.11: apartar y anular sin parar dejaba un producto fuera de la venta todo el turno. */
    @Test
    void lasAnulacionesDeGraciaSeAcaban() throws Exception {
        marcarCasilla(ana);
        Tienda hoy = tiendaAbierta(5);
        abrirCaja(hoy);
        for (int vez = 1; vez <= 2; vez++) {
            String arrepentida = pedirEnEfectivo(ana, hoy, 1);
            api.perform(con(ana, post("/api/student/orders/{id}/cancel", arrepentida))).andExpect(status().isOk());
        }
        assertThat(faltas()).isEqualTo("0");

        String tercera = pedirEnEfectivo(ana, hoy, 1);
        String hasta = valor(api.perform(con(ana, get("/api/student/orders/{id}", tercera))).andReturn().getResponse(),
                "freeCancelUntil");
        assertThat(OffsetDateTime.parse(hasta)).isBefore(OffsetDateTime.now());
        api.perform(con(ana, post("/api/student/orders/{id}/cancel", tercera))).andExpect(status().isOk());
        assertThat(faltas()).isEqualTo("1");
    }

    /** RN-08: un pedido para otro día dejaba sin vender lo que hoy está en el carrito. */
    @Test
    void sePideSoloParaHoy() throws Exception {
        marcarCasilla(ana);
        cambiarAnticipacion("0");
        try {
            pedir(ana, "CASH", 1, "0.75").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP007"))
                    .andExpect(jsonPath("$.detail").value("Los pedidos son solo para hoy: elige un turno de hoy"));
            api.perform(get("/api/public/locations/{id}/turns", tienda.escuela())).andExpect(jsonPath("$").isEmpty());
            pedirEnEfectivo(ana, tiendaAbierta(5), 1);
        } finally {
            cambiarAnticipacion("7");                    // la usan las demás pruebas: ver StoreTest
        }
    }

    /** RF-PED-01.25: un carrito tiene un solo stock para todos sus turnos, y lo de la tarde no se aparta en la mañana. */
    @Test
    void sePideDesdeUnaHoraAntesDelTurno() throws Exception {
        marcarCasilla(ana);
        cambiarAnticipacion("0");
        try {
            Tienda lejos = tiendaQueAbreEn(90);
            assumeTrue(lejos != null, "A esta hora ya no cabe otro turno hoy");
            String abre = valor(api.perform(get("/api/public/locations/{id}/turns", lejos.escuela())).andExpect(status().isOk())
                    .andReturn().getResponse(), "ordersOpenAt");
            assertThat(OffsetDateTime.parse(abre).toInstant()).isEqualTo(lejos.apertura().minusHours(1).toInstant());
            api.perform(con(ana, conJson(post("/api/student/orders"),
                            pedidoDeAgua(lejos, "CASH", 1, UUID.randomUUID().toString()))))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP007"))
                    .andExpect(jsonPath("$.detail").value(startsWith("Todavía no: para ese turno se pide desde las ")));
            pedirEnEfectivo(ana, tiendaQueAbreEn(30), 1);
        } finally {
            cambiarAnticipacion("7");                    // la usan las demás pruebas: ver StoreTest
        }
    }

    /** RF-PED-03.10: lo pagado con TiendaCoin se guarda, como lo pagado por transferencia. */
    @Test
    void loPagadoConTiendaCoinNoSeAnulaConElTurnoEmpezado() throws Exception {
        Tienda hoy = tiendaAbierta(5);
        abrirCaja(hoy);
        Dispositivo eva = clienteConMonedas("2");
        String datos = """
                {"paymentMethod":"STORE_COIN","requestKey":"%s","scheduleId":"%s","serviceDate":"%s",
                 "items":[{"productId":"%s","quantity":1,"unitCoins":0.681818}]}"""
                .formatted(UUID.randomUUID(), hoy.turno(), hoy.dia(), hoy.producto());
        String pedido = valor(api.perform(con(eva, conJson(post("/api/student/orders"), datos))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.freeCancelUntil").isNotEmpty()).andReturn().getResponse(), "id");
        api.perform(con(eva, get("/api/student/orders"))).andExpect(jsonPath("$.items[0].freeCancelUntil").isNotEmpty());
        envejecer(pedido, "free_cancel_until = now() - interval '1 second'");
        api.perform(con(eva, post("/api/student/orders/{id}/cancel", pedido))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AP012"));
        api.perform(con(eva, get("/api/student/orders/{id}", pedido))).andExpect(jsonPath("$.status").value("VERIFIED"));
    }

    /** RF-PED-01.24: quitar casi todo a última hora era anular tarde sin la falta. */
    @Test
    void conElTurnoEmpezadoNoSeQuitanProductos() throws Exception {
        marcarCasilla(ana);
        Tienda hoy = tiendaAbierta(5);
        abrirCaja(hoy);
        String pedido = pedirEnEfectivo(ana, hoy, 1);
        String linea = "{\"productId\":\"%s\",\"quantity\":2,\"unitPrice\":0.75}".formatted(hoy.producto());
        api.perform(con(ana, conJson(post("/api/student/orders/{id}/items", pedido), linea))).andExpect(status().isOk());
        String sobrante = consultaComoPropietario("SELECT id FROM order_items WHERE order_id = '" + pedido + "' AND quantity = 2");
        envejecer(pedido, "free_cancel_until = now() - interval '1 second'");
        sinReglas("UPDATE order_items SET created_at = now() - interval '10 minutes' WHERE id = ?::uuid RETURNING id", sobrante);
        api.perform(con(ana, delete("/api/student/orders/{id}/items/{linea}", pedido, sobrante))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AP012"));
    }

    @Test
    void nadieVeNiAnulaElPedidoDeOtro() throws Exception {
        marcarCasilla(ana);
        String pedido = valor(pedir(ana, "CASH", 1, "0.75").andReturn().getResponse(), "id");
        Dispositivo eva = nuevoEstudiante();
        api.perform(con(eva, get("/api/student/orders/{id}", pedido))).andExpect(status().isNotFound());
        api.perform(con(eva, post("/api/student/orders/{id}/cancel", pedido))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AP010"));
        api.perform(con(ana, get("/api/student/orders/{id}", pedido))).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_CASH"));
    }

    @Test
    void loDigitalPagadoConTiendaCoinSeEntregaAlInstante() throws Exception {
        comoAdministrador("SELECT version::text FROM fn_publish_legal_document('REGLAMENTO_MONEDAS', 'Reglamento',"
                + " 'https://amaicoin.example/reglamento', repeat('a', 64))");
        comoAdministrador("SELECT fn_coin_admin_adjust(?, 2, 'prueba')::text", ana.usuario());
        String prenda = comoAdministrador("INSERT INTO products (name, price, type, avatar_slot, avatar_asset_key) VALUES"
                + " ('Gorra de prueba', 1.10, 'AVATAR_ITEM', 'HAT', 'gorra_' || floor(random() * 1e9)::bigint) RETURNING id");
        marcarCasilla(ana);
        api.perform(con(ana, put("/api/student/consents/REGLAMENTO_MONEDAS"))).andExpect(status().isNoContent());

        api.perform(con(ana, get("/api/student/digital-catalog"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].productId").value(hasItem(prenda)));
        String datos = """
                {"paymentMethod":"STORE_COIN","requestKey":"%s","items":[{"productId":"%s","unitCoins":1}]}"""
                .formatted(UUID.randomUUID(), prenda);
        api.perform(con(ana, conJson(post("/api/student/orders"), datos))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.totalCoins").value(1.0))
                .andExpect(jsonPath("$.pickup").isEmpty());
        assertThat(consultaComoPropietario("SELECT balance = 1 FROM coin_balances WHERE user_id = '" + ana.usuario() + "'"))
                .isEqualTo("t");
        api.perform(con(ana, get("/api/student/digital-catalog")))
                .andExpect(jsonPath("$[?(@.productId == '" + prenda + "')]").isEmpty());
    }

    /** Está bloqueado en el panel: solo lo cambia el propietario de la base. */
    private static void cambiarAnticipacion(String dias) throws Exception {
        comoAdministrador("UPDATE app_settings SET value = ? WHERE key = 'max_preorder_days' RETURNING value", dias);
    }

    private String faltas() throws Exception {
        return consultaComoPropietario("SELECT fn_missed_pickups('" + ana.usuario() + "')");
    }

    private ResultActions catalogoDe(Dispositivo quien) throws Exception {
        return api.perform(con(quien, get("/api/student/catalog").param("locationId", tienda.escuela().toString())
                .param("at", tienda.apertura().toString()))).andExpect(status().isOk());
    }

    private ResultActions catalogo() throws Exception {
        return api.perform(get("/api/public/catalog").param("locationId", tienda.escuela().toString())
                .param("at", tienda.apertura().toString())).andExpect(status().isOk());
    }

    private ResultActions pedir(Dispositivo quien, String pago, int cantidad, String precio) throws Exception {
        return pedir(quien, pago, cantidad, precio, UUID.randomUUID().toString());
    }

    private ResultActions pedir(Dispositivo quien, String pago, int cantidad, String precio, String clave) throws Exception {
        String datos = """
                {"paymentMethod":"%s","requestKey":"%s","scheduleId":"%s","serviceDate":"%s",
                 "items":[{"productId":"%s","quantity":%d,"unitPrice":%s}]}"""
                .formatted(pago, clave, tienda.turno(), tienda.dia(), tienda.producto(), cantidad, precio);
        return api.perform(con(quien, conJson(post("/api/student/orders"), datos)));
    }
}
