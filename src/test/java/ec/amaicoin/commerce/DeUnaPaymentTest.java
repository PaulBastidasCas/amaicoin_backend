package ec.amaicoin.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.files.FileStorage;
import ec.amaicoin.files.LocalStorage;
import ec.amaicoin.support.StoreTest;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

/** RF-PAG-01, RF-PAG-04 y RF-PED-02: pagar con una captura, revisarla y reclamar si se rechaza. */
class DeUnaPaymentTest extends StoreTest {

    @Autowired
    private FileStorage archivos;

    private Tienda tienda;
    private Dispositivo admin;

    @BeforeEach
    void preparar() throws Exception {
        tienda = nuevaTienda(10);
        admin = administrador();
    }

    @Test
    void laCapturaSeGuardaUnaVezYSuDireccionNoSale() throws Exception {
        Dispositivo ana = clienteNuevo();
        int antes = guardadas();
        byte[] captura = captura();
        String clave = clave();
        MockHttpServletResponse creado = pedir(ana, clave, captura).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION")).andReturn().getResponse();
        assertThat(creado.getContentAsString()).doesNotContain("archivos.invalid");
        assertThat(guardadas()).isEqualTo(antes + 1);

        // Reintentar no crea otro pedido ni deja otra captura.
        pedir(ana, clave, captura).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(valor(creado, "id")));
        assertThat(guardadas()).isEqualTo(antes + 1);

        // Usar la misma captura en otro pedido, tampoco.
        pedir(ana, clave(), captura).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE"))
                .andExpect(jsonPath("$.detail").value("Esa captura ya se usó en otro pedido"));
        pedir(ana, clave(), "<svg/>".getBytes(StandardCharsets.UTF_8)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IMAGE"));
        assertThat(guardadas()).isEqualTo(antes + 1);
    }

    /** Cada captura se guarda antes de saber si la base acepta el pedido. */
    @Test
    void enviarMuchasCapturasSeguidasSeFrena() throws Exception {
        Dispositivo ana = clienteNuevo();
        byte[] otroArchivo = "no es una imagen".getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < 10; i++) {
            pedir(ana, clave(), otroArchivo).andExpect(status().isBadRequest());
        }
        pedir(ana, clave(), captura()).andExpect(status().isTooManyRequests());
        pedir(clienteNuevo(), clave(), captura()).andExpect(status().isCreated());
    }

    @Test
    void elAdministradorMiraLaCapturaYValida() throws Exception {
        Dispositivo ana = clienteNuevo();
        String pedido = valor(pedir(ana, clave(), captura()).andReturn().getResponse(), "id");
        String otro = valor(pedir(ana, clave(), captura()).andReturn().getResponse(), "id");
        porValidar().andExpect(jsonPath("$.items[*].orderId").value(hasItem(pedido)));
        api.perform(con(admin, get("/api/admin/payments/{id}/receipt", pedido))).andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value(startsWith("data:image/png")))
                .andExpect(jsonPath("$.expiresInSeconds").value(60));
        api.perform(con(admin, get("/api/admin/payments/{id}/receipt", UUID.randomUUID()))).andExpect(status().isNotFound());
        api.perform(con(ana, get("/api/admin/payments/{id}/receipt", pedido))).andExpect(status().isForbidden());

        String referencia = "TX" + UUID.randomUUID().toString().substring(0, 13);
        validar(pedido, referencia).andExpect(status().isNoContent());
        validar(pedido, referencia).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP001"));
        validar(otro, referencia).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Ese número de transacción ya está en otro pedido"));
        porValidar().andExpect(jsonPath("$.items[*].orderId").value(not(hasItem(pedido))));
        api.perform(con(ana, get("/api/student/orders/{id}", pedido))).andExpect(jsonPath("$.status").value("VERIFIED"));
    }

    @Test
    void unInvitadoPideConsultaYReclamaConSuQr() throws Exception {
        String qr = valor(pedirComoInvitado("DEUNA").andExpect(status().isCreated())
                .andExpect(jsonPath("$.order.status").value("PENDING_VERIFICATION"))
                .andExpect(jsonPath("$.order.pickupCode").isNotEmpty())
                .andExpect(jsonPath("$.order.itemsSummary").value("1x Agua"))
                .andReturn().getResponse(), "qrToken");
        String pedido = consultaComoPropietario("SELECT id FROM orders WHERE qr_token = '" + qr + "'");
        consultarComoInvitado("no-existe").andExpect(status().isNotFound());
        reclamarComoInvitado(qr).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP001"));

        rechazar(pedido, false).andExpect(status().isNoContent());
        consultarComoInvitado(qr).andExpect(status().isOk())
                .andExpect(jsonPath("$.order.status").value("CANCELLED"))
                .andExpect(jsonPath("$.order.claimUntil").isNotEmpty());
        reclamarComoInvitado(qr).andExpect(status().isNoContent());
        responder(pedido, "PAYMENT_FOUND", "\"TX" + UUID.randomUUID().toString().substring(0, 13) + "\"")
                .andExpect(status().isNoContent());
        consultarComoInvitado(qr).andExpect(jsonPath("$.order.claimStatus").value("PAYMENT_FOUND"))
                .andExpect(jsonPath("$.order.claimAnswer").value("Ya lo revisamos"));
    }

    @Test
    void unInvitadoSoloPagaConDeUnaYSuCapturaNoQuedaSuelta() throws Exception {
        int antes = guardadas();
        pedirComoInvitado("CASH").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP014"));
        api.perform(conCaptura("/api/guest/orders", pedido("DEUNA", "corta-123"), captura()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP007"));
        assertThat(guardadas()).isEqualTo(antes);
    }

    /** RF-PED-02.7: de 10 aguas, los invitados apartan 3 mientras nadie valide sus pagos. */
    @Test
    void losInvitadosNoApartanTodoElStock() throws Exception {
        int antes = guardadas();
        for (int i = 0; i < 3; i++) {
            pedirComoInvitado("DEUNA").andExpect(status().isCreated());
        }
        pedirComoInvitado("DEUNA").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP013"));
        assertThat(guardadas()).isEqualTo(antes + 3);
        pedir(clienteNuevo(), clave(), captura()).andExpect(status().isCreated());

        // Al rechazarlos todos juntos, vuelve a haber sitio.
        String pedidos = consultaComoPropietario("SELECT string_agg('\"' || id || '\"', ',') FROM orders"
                + " WHERE user_id IS NULL AND cart_id = '" + tienda.carrito() + "'");
        rechazarVarios(clienteNuevo(), pedidos).andExpect(status().isForbidden());
        rechazarVarios(admin, "").andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("orderIds"));
        rechazarVarios(admin, pedidos).andExpect(status().isOk()).andExpect(jsonPath("$.rejected.length()").value(3))
                .andExpect(jsonPath("$.skipped").isEmpty());
        rechazarVarios(admin, pedidos).andExpect(status().isOk()).andExpect(jsonPath("$.rejected").isEmpty())
                .andExpect(jsonPath("$.skipped.length()").value(3)).andExpect(jsonPath("$.skipped[0].code").value("AP001"));
        pedirComoInvitado("DEUNA").andExpect(status().isCreated());
    }

    /** Con tres capturas inventadas, una cuenta recién creada dejaba sin producto a los demás. */
    @Test
    void unaCuentaNuevaNoApartaTodoElStock() throws Exception {
        tienda = nuevaTienda(30);
        Dispositivo ana = clienteNuevo();
        pedir(ana, 6).andExpect(status().isCreated());
        api.perform(con(ana, get("/api/student/catalog").param("locationId", tienda.escuela().toString())
                        .param("at", tienda.apertura().toString()))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].availableStock").value(24)).andExpect(jsonPath("$[0].reservableUnits").value(4));
        pedir(ana, 5).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP013"));
        pedir(ana, 4).andExpect(status().isCreated());

        // Entre todas las cuentas nuevas, el 60 %: 18 de 30.
        pedir(clienteNuevo(), 8).andExpect(status().isCreated());
        pedir(clienteNuevo(), 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP013"));
    }

    @Test
    void elAdministradorPuedeApagarLosPedidosSinCuenta() throws Exception {
        String hecho = clave();
        String qr = valor(api.perform(conCaptura("/api/guest/orders", pedido("DEUNA", hecho), captura()))
                .andExpect(status().isCreated()).andReturn().getResponse(), "qrToken");
        cambiarPedidosDeInvitado(true, false);
        try {
            api.perform(get("/api/public/config")).andExpect(jsonPath("$.guestOrders").value(false));
            int antes = guardadas();
            pedirComoInvitado("DEUNA").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP014"));
            assertThat(guardadas()).isEqualTo(antes);
            // Quien no recibió la respuesta de un pedido hecho antes de apagarlos todavía recupera su QR.
            api.perform(conCaptura("/api/guest/orders", pedido("DEUNA", hecho), captura())).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.qrToken").value(qr));
            assertThat(guardadas()).isEqualTo(antes);
            pedir(clienteNuevo(), clave(), captura()).andExpect(status().isCreated());
        } finally {
            cambiarPedidosDeInvitado(false, true);
        }
        pedirComoInvitado("DEUNA").andExpect(status().isCreated());
    }

    @Test
    void unEstudianteReclamaSuComprobanteRechazado() throws Exception {
        Dispositivo ana = clienteNuevo();
        String pedido = valor(pedir(ana, clave(), captura()).andReturn().getResponse(), "id");
        api.perform(con(admin, conJson(post("/api/admin/payments/{id}/reject", pedido), "{}")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("fake"));
        rechazar(pedido, true).andExpect(status().isNoContent());
        api.perform(con(ana, get("/api/student/receipts"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].claimUntil").isNotEmpty())
                .andExpect(jsonPath("$.items[0].receiptImageUrl").doesNotExist());

        reclamar(nuevoEstudiante(), pedido).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AP010"));
        reclamar(ana, pedido).andExpect(status().isNoContent());
        reclamar(ana, pedido).andExpect(status().isNoContent());
        api.perform(con(admin, get("/api/admin/receipt-claims").param("size", "100"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.orderId == '" + pedido + "')].message").value(hasItem("Sí pagué")))
                .andExpect(jsonPath("$.items[?(@.orderId == '" + pedido + "')].fakeReceipts").value(hasItem(1)));

        responder(pedido, "REJECTED", "null").andExpect(status().isNoContent());
        reclamar(ana, pedido).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP001"));
        api.perform(con(admin, get("/api/admin/receipt-claims").param("open", "false").param("size", "100")))
                .andExpect(jsonPath("$.items[*].orderId").value(hasItem(pedido)));
        api.perform(con(ana, get("/api/student/receipts")))
                .andExpect(jsonPath("$.items[0].claimStatus").value("REJECTED"))
                .andExpect(jsonPath("$.items[0].answer").value("Ya lo revisamos"));
    }

    private int guardadas() {
        return ((LocalStorage) archivos).count();
    }

    private ResultActions pedir(Dispositivo quien, String clave, byte[] captura) throws Exception {
        return api.perform(conCaptura("/api/student/orders", pedido("DEUNA", clave), captura)
                .header("Authorization", "Bearer " + quien.jwt()));
    }

    private ResultActions pedir(Dispositivo quien, int cantidad) throws Exception {
        return api.perform(conCaptura("/api/student/orders", pedidoDeAgua(tienda, "DEUNA", cantidad, clave()), captura())
                .header("Authorization", "Bearer " + quien.jwt()));
    }

    private ResultActions pedirComoInvitado(String pago) throws Exception {
        return api.perform(conCaptura("/api/guest/orders", pedido(pago, clave()), captura()));
    }

    private ResultActions porValidar() throws Exception {
        return api.perform(con(admin, get("/api/admin/payments").param("size", "100"))).andExpect(status().isOk());
    }

    private ResultActions validar(String pedido, String referencia) throws Exception {
        return api.perform(con(admin, conJson(post("/api/admin/payments/{id}/validate", pedido),
                "{\"reference\":\"" + referencia + "\"}")));
    }

    private ResultActions rechazar(String pedido, boolean falso) throws Exception {
        return api.perform(con(admin, conJson(post("/api/admin/payments/{id}/reject", pedido), "{\"fake\":" + falso + "}")));
    }

    /** @param pedidos los ids, entre comillas y separados por comas */
    private ResultActions rechazarVarios(Dispositivo quien, String pedidos) throws Exception {
        return api.perform(con(quien, conJson(post("/api/admin/payments/reject"),
                "{\"orderIds\":[" + pedidos + "],\"fake\":false}")));
    }

    private void cambiarPedidosDeInvitado(boolean visto, boolean nuevo) throws Exception {
        api.perform(con(admin, conJson(put("/api/admin/settings/guest_orders_enabled"),
                "{\"value\":\"" + nuevo + "\",\"previousValue\":\"" + visto + "\"}"))).andExpect(status().isOk());
    }

    private ResultActions reclamar(Dispositivo quien, String pedido) throws Exception {
        return api.perform(con(quien, conJson(post("/api/student/receipts/{id}/claim", pedido), "{\"message\":\"Sí pagué\"}")));
    }

    private ResultActions reclamarComoInvitado(String qr) throws Exception {
        return api.perform(conJson(post("/api/guest/orders/claims"), "{\"qrToken\":\"" + qr + "\",\"reference\":\"TX-1\"}"));
    }

    private ResultActions consultarComoInvitado(String qr) throws Exception {
        return api.perform(conJson(post("/api/guest/orders/search"), "{\"qrToken\":\"" + qr + "\"}"));
    }

    private ResultActions responder(String pedido, String resultado, String referencia) throws Exception {
        String reclamo = consultaComoPropietario("SELECT id FROM receipt_claims WHERE order_id = '" + pedido + "'");
        return api.perform(con(admin, conJson(post("/api/admin/receipt-claims/{id}/resolve", reclamo),
                "{\"outcome\":\"%s\",\"answer\":\"Ya lo revisamos\",\"reference\":%s}".formatted(resultado, referencia))));
    }

    private String pedido(String pago, String clave) {
        return pedidoDeAgua(tienda, pago, 1, clave);
    }

    private static String clave() {
        return UUID.randomUUID().toString();
    }
}
