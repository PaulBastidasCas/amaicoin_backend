package ec.amaicoin.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.files.FileStorage;
import ec.amaicoin.files.ImageFile;
import ec.amaicoin.files.LocalStorage;
import ec.amaicoin.jobs.ReceiptJobs;
import ec.amaicoin.support.StoreTest;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/** RF-PAG-01, RF-PAG-04 y RF-PED-02: apartar, pagar, enviar la captura, revisarla y reclamar si se rechaza. */
class DeUnaPaymentTest extends StoreTest {

    @Autowired
    private FileStorage archivos;

    @Autowired
    private ReceiptJobs tareas;

    private Tienda tienda;
    private Dispositivo admin;

    @BeforeEach
    void preparar() throws Exception {
        tienda = nuevaTienda(10);
        admin = administrador();
    }

    /** Primero se aparta y después se transfiere: nadie paga por algo que ya se vendió. */
    @Test
    void elPedidoSeApartaAntesDePagarYLaCapturaSeGuardaUnaVez() throws Exception {
        Dispositivo ana = clienteNuevo();
        int antes = guardadas();
        String clave = clave();
        String id = valor(apartar(ana, clave).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"))
                .andExpect(jsonPath("$.receiptDueAt").isNotEmpty()).andExpect(jsonPath("$.receiptSentAt").isEmpty())
                .andReturn().getResponse(), "id");
        apartar(ana, clave).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id));
        porValidar().andExpect(jsonPath("$.items[*].orderId").value(not(hasItem(id))));     // no hay nada que mirar

        byte[] captura = captura();
        String numero = transaccion();
        MockHttpServletResponse enviada = enviarCaptura(ana, id, captura, numero).andExpect(status().isOk())
                .andExpect(jsonPath("$.late").value(false)).andExpect(jsonPath("$.order.receiptDueAt").isEmpty())
                .andExpect(jsonPath("$.order.receiptSentAt").isNotEmpty())
                .andExpect(jsonPath("$.order.receiptRetryUntil").isNotEmpty()).andReturn().getResponse();
        assertThat(enviada.getContentAsString()).doesNotContain("archivos.invalid");
        enviarCaptura(ana, id, captura, numero).andExpect(status().isOk());                 // se perdió la respuesta: la repite
        porValidar().andExpect(jsonPath("$.items[*].orderId").value(not(hasItem(id))));     // todavía la puede cambiar
        yaNoSeCambia(id);
        enviarCaptura(ana, id, captura(), numero).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP001"));
        assertThat(guardadas()).isEqualTo(antes + 1);
        porValidar().andExpect(jsonPath("$.items[?(@.orderId == '" + id + "')].claimedReference").value(hasItem(numero)));
    }

    /** RF-PAG-01.21: se equivocó de foto. La primera se borra enseguida, y solo hay un segundo intento. */
    @Test
    void unaCapturaEquivocadaSeCambiaUnaVez() throws Exception {
        Dispositivo ana = clienteNuevo();
        String id = apartarConDeUna(ana, tienda, 1);
        int antes = guardadas();
        enviarCaptura(ana, id, captura(), transaccion()).andExpect(status().isOk());
        String equivocada = consultaComoPropietario("SELECT receipt_image_url FROM orders WHERE id = '" + id + "'");
        validar(id, transaccion()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP001"));

        byte[] buena = captura();
        String numero = transaccion();
        enviarCaptura(ana, id, buena, numero).andExpect(status().isOk())
                .andExpect(jsonPath("$.order.receiptRetryUntil").isEmpty());
        assertThat(guardadas()).isEqualTo(antes + 1);
        assertThat(consultaComoPropietario("SELECT receipt_image_url <> '" + equivocada + "' AND discarded_receipt_url IS NULL"
                + " FROM orders WHERE id = '" + id + "'")).isEqualTo("t");
        porValidar().andExpect(jsonPath("$.items[?(@.orderId == '" + id + "')].claimedReference").value(hasItem(numero)));
        enviarCaptura(ana, id, captura(), transaccion()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP001"));
        enviarCaptura(ana, id, buena, numero).andExpect(status().isOk());
        assertThat(guardadas()).isEqualTo(antes + 1);
    }

    /** Si Cloudinary no respondió al cambiarla, la tarea de cada minuto termina de borrarla. */
    @Test
    void laCapturaReemplazadaQueQuedoSeBorraDespues() throws Exception {
        String id = pagarConDeUna(clienteNuevo(), tienda, 1);
        String olvidada = archivos.saveReceipt(ImageFile.of(new MockMultipartFile("receipt", captura())));
        int antes = guardadas();
        envejecer(id, "discarded_receipt_url = '" + olvidada + "'");
        tareas.deleteDiscarded();
        tareas.deleteDiscarded();
        assertThat(guardadas()).isEqualTo(antes - 1);
        assertThat(consultaComoPropietario("SELECT discarded_receipt_url IS NULL AND receipt_image_url IS NOT NULL FROM orders"
                + " WHERE id = '" + id + "'")).isEqualTo("t");
    }

    /** RF-PAG-01.22 y RF-PAG-01.23: validar el pago de otro avisa, y si ya pasó se corrige. */
    @Test
    void validarElPedidoEquivocadoAvisaYSeCorrige() throws Exception {
        Dispositivo ana = clienteNuevo();
        Dispositivo beto = clienteNuevo();
        String numero = transaccion();
        String deAna = pagarConDeUna(ana, tienda, 1);
        String deBeto = apartarConDeUna(beto, tienda, 1);
        enviarCaptura(beto, deBeto, captura(), numero).andExpect(status().isOk());
        yaNoSeCambia(deBeto);

        validarSinConfirmar(deAna, numero).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP021"));
        validar(deAna, numero).andExpect(status().isNoContent());
        validar(deBeto, numero).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE"));

        corregir(administradorSinConfirmar(), deAna, "null").andExpect(status().isPreconditionRequired());
        corregir(ana, deAna, "null").andExpect(status().isForbidden());
        corregir(admin, deAna, "null").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"));
        validarSinConfirmar(deBeto, numero).andExpect(status().isNoContent());
        String suyo = consultaComoPropietario("SELECT claimed_reference FROM orders WHERE id = '" + deAna + "'");
        validarSinConfirmar(deAna, suyo).andExpect(status().isNoContent());
        corregir(admin, deAna, "\"" + transaccion() + "\"").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("VERIFIED"));
        corregir(admin, deAna, "\"" + numero + "\"").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE"));
    }

    @Test
    void unaCapturaRechazadaNoQuedaGuardada() throws Exception {
        Dispositivo ana = clienteNuevo();
        byte[] captura = captura();
        enviarCaptura(ana, apartarConDeUna(ana, tienda, 1), captura, transaccion()).andExpect(status().isOk());
        String otro = apartarConDeUna(ana, tienda, 1);
        int antes = guardadas();
        enviarCaptura(ana, otro, captura, transaccion()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE"))
                .andExpect(jsonPath("$.detail").value("Esa captura ya se usó en otro pedido"));
        enviarCaptura(ana, otro, "<svg/>".getBytes(StandardCharsets.UTF_8), transaccion()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IMAGE"));
        enviarCaptura(ana, otro, captura(), " ").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("reference"));
        enviarCaptura(clienteNuevo(), otro, captura(), transaccion()).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AP010"));
        enviarCaptura(ana, pedirEnEfectivo(ana, tienda, 1), captura(), transaccion()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AP007"));
        assertThat(guardadas()).isEqualTo(antes);
    }

    /** Pagó, pero su captura llegó tarde: el producto ya es de otro, y su dinero queda a la vista del administrador. */
    @Test
    void unaCapturaTardiaVaADevoluciones() throws Exception {
        Dispositivo ana = clienteNuevo();
        String id = apartarConDeUna(ana, tienda, 1);
        envejecer(id, "receipt_due_at = now() - interval '1 minute'");
        tareas.expireHolds();
        api.perform(con(ana, get("/api/student/orders/{id}", id))).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("NOT_PAID"));

        String numero = transaccion();
        enviarCaptura(ana, id, captura(), numero).andExpect(status().isOk()).andExpect(jsonPath("$.late").value(true))
                .andExpect(jsonPath("$.order.status").value("CANCELLED"));
        String fila = "$.items[?(@.orderId == '" + id + "')]";
        api.perform(con(admin, get("/api/admin/refunds").param("size", "100"))).andExpect(status().isOk())
                .andExpect(jsonPath(fila + ".claimedReference").value(hasItem(numero)))
                .andExpect(jsonPath(fila + ".receiptWasLate").value(hasItem(true)))
                .andExpect(jsonPath(fila + ".hasReceipt").value(hasItem(true)));
    }

    /** Quizá el equivocado sea el otro pedido: rechazarla dejaba al cliente sin nada que reclamar. */
    @Test
    void unNumeroYaValidadoSeRecibeYSeSenala() throws Exception {
        String numero = transaccion();
        validar(pagarConDeUna(clienteNuevo(), tienda, 1), numero).andExpect(status().isNoContent());

        Dispositivo ana = clienteNuevo();
        String aTiempo = apartarConDeUna(ana, tienda, 1);
        String tardio = apartarConDeUna(ana, tienda, 1);
        enviarCaptura(ana, aTiempo, captura(), numero).andExpect(status().isOk()).andExpect(jsonPath("$.late").value(false));
        yaNoSeCambia(aTiempo);
        porValidar().andExpect(jsonPath("$.items[?(@.orderId == '" + aTiempo + "')].referenceRepeated").value(hasItem(true)));
        validar(aTiempo, numero).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE"));

        envejecer(tardio, "receipt_due_at = now() - interval '1 minute'");
        tareas.expireHolds();
        enviarCaptura(ana, tardio, captura(), numero).andExpect(status().isOk()).andExpect(jsonPath("$.late").value(true));
        api.perform(con(admin, get("/api/admin/refunds").param("size", "100"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.orderId == '" + tardio + "')].referenceRepeated").value(hasItem(true)));
    }

    /** Se cuentan antes de leerlas, aunque después no sirvan. */
    @Test
    void enviarMuchasCapturasSeguidasSeFrena() throws Exception {
        Dispositivo ana = clienteNuevo();
        String pedido = apartarConDeUna(ana, tienda, 1);
        byte[] otroArchivo = "no es una imagen".getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < 10; i++) {
            enviarCaptura(ana, pedido, otroArchivo, transaccion()).andExpect(status().isBadRequest());
        }
        enviarCaptura(ana, pedido, captura(), transaccion()).andExpect(status().isTooManyRequests());
        pagarConDeUna(clienteNuevo(), tienda, 1);
    }

    /** El panel avisa en pantalla. Con el turno ya empezado y 10 minutos de espera, además urge. */
    @Test
    void elPanelSabeCuantasCapturasEsperan() throws Exception {
        String pedido = pagarConDeUna(clienteNuevo(), tiendaAbierta(5), 1);
        api.perform(con(admin, get("/api/admin/payments/waiting"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.waiting").value(greaterThanOrEqualTo(1)));
        envejecer(pedido, "receipt_sent_at = now() - interval '30 minutes'");
        api.perform(con(admin, get("/api/admin/payments/waiting"))).andExpect(jsonPath("$.urgent").value(greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.oldestMinutes").value(greaterThanOrEqualTo(30)));
        rechazar(pedido, false).andExpect(status().isNoContent());
    }

    @Test
    void elAdministradorMiraLaCapturaYValida() throws Exception {
        Dispositivo ana = clienteNuevo();
        String pedido = pagarConDeUna(ana, tienda, 1);
        String otro = pagarConDeUna(ana, tienda, 1);
        porValidar().andExpect(jsonPath("$.items[*].orderId").value(hasItem(pedido)));
        api.perform(con(admin, get("/api/admin/payments/{id}/receipt", pedido))).andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value(startsWith("data:image/png")))
                .andExpect(jsonPath("$.expiresInSeconds").value(60));
        api.perform(con(admin, get("/api/admin/payments/{id}/receipt", UUID.randomUUID()))).andExpect(status().isNotFound());
        api.perform(con(ana, get("/api/admin/payments/{id}/receipt", pedido))).andExpect(status().isForbidden());

        String referencia = transaccion();
        validar(apartarConDeUna(ana, tienda, 1), referencia).andExpect(status().isConflict())      // falta su captura
                .andExpect(jsonPath("$.code").value("AP001"));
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
                .andExpect(jsonPath("$.order.receiptDueAt").isNotEmpty())
                .andExpect(jsonPath("$.order.receiptSent").value(false))
                .andExpect(jsonPath("$.order.pickupCode").isNotEmpty())
                .andExpect(jsonPath("$.order.itemsSummary").value("1x Agua"))
                .andReturn().getResponse(), "qrToken");
        String pedido = consultaComoPropietario("SELECT id FROM orders WHERE qr_token = '" + qr + "'");
        consultarComoInvitado("no-existe").andExpect(status().isNotFound());
        enviarCapturaDeInvitado("no-existe", captura(), transaccion()).andExpect(status().isForbidden());
        enviarCapturaDeInvitado(qr, captura(), transaccion()).andExpect(status().isOk())
                .andExpect(jsonPath("$.late").value(false)).andExpect(jsonPath("$.order.order.receiptSent").value(true));
        reclamarComoInvitado(qr).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP001"));

        consultarComoInvitado(qr).andExpect(jsonPath("$.order.receiptRetryUntil").isNotEmpty());
        yaNoSeCambia(pedido);
        rechazar(pedido, false).andExpect(status().isNoContent());
        consultarComoInvitado(qr).andExpect(status().isOk())
                .andExpect(jsonPath("$.order.status").value("CANCELLED"))
                .andExpect(jsonPath("$.order.claimUntil").isNotEmpty());
        reclamarComoInvitado(qr).andExpect(status().isNoContent());
        responder(pedido, "PAYMENT_FOUND", "\"" + transaccion() + "\"").andExpect(status().isNoContent());
        consultarComoInvitado(qr).andExpect(jsonPath("$.order.claimStatus").value("PAYMENT_FOUND"))
                .andExpect(jsonPath("$.order.claimAnswer").value("Ya lo revisamos"));
    }

    /** Su clave es el único secreto que tiene antes de recibir el QR. */
    @Test
    void unInvitadoSoloPagaConDeUnaYConUnaClaveLarga() throws Exception {
        pedirComoInvitado("CASH").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP014"));
        api.perform(conJson(post("/api/guest/orders"), pedido("DEUNA", "corta-123")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP007"));
    }

    /** RF-PED-02.7: de 10 aguas, los invitados apartan 3 mientras nadie valide sus pagos. */
    @Test
    void losInvitadosNoApartanTodoElStock() throws Exception {
        for (int i = 0; i < 3; i++) {
            pedirComoInvitado(tienda);
        }
        pedirComoInvitado("DEUNA").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP013"));
        apartarConDeUna(clienteNuevo(), tienda, 1);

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

    /**
     * Sin pagar nada, una cuenta recién creada dejaba sin producto a los demás. El tope que comparten todas las nuevas rige cuando
     * el carrito ya tiene clientes: el primer día, todas lo son.
     */
    @Test
    void unaCuentaNuevaNoApartaTodoElStock() throws Exception {
        tienda = nuevaTienda(10);
        Dispositivo ana = clienteNuevo();
        pedir(ana, 2).andExpect(status().isCreated());
        api.perform(con(ana, get("/api/student/catalog").param("locationId", tienda.escuela().toString())
                        .param("at", tienda.apertura().toString()))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].availableStock").value(8)).andExpect(jsonPath("$[0].reservableUnits").value(1));
        pedir(ana, 2).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP013"));
        pedir(ana, 1).andExpect(status().isCreated());

        // Entre todas las cuentas nuevas, el 60 % serían 6 de 10; con el carrito recién abierto, pasan. Tres ya no lo vacían.
        pedir(clienteNuevo(), 3).andExpect(status().isCreated());
        pedir(clienteNuevo(), 3).andExpect(status().isCreated());
    }

    /** RF-PAG-01.17: encadenar apartados sin pagar dejaba un producto fuera de la venta todo el turno. */
    @Test
    void apartarDosVecesSinPagarEsperaHastaManana() throws Exception {
        Dispositivo ana = clienteNuevo();
        for (int i = 0; i < 2; i++) {
            envejecer(apartarConDeUna(ana, tienda, 1), "receipt_due_at = now() - interval '1 minute'");
            tareas.expireHolds();
        }
        pedir(ana, 1).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AP003"))
                .andExpect(jsonPath("$.detail").value(startsWith("Hoy apartaste 2 pedidos")));
        pedirEnEfectivo(ana, tienda, 1);
    }

    @Test
    void elAdministradorPuedeApagarLosPedidosSinCuenta() throws Exception {
        String hecho = clave();
        String qr = valor(api.perform(conJson(post("/api/guest/orders"), pedido("DEUNA", hecho)))
                .andExpect(status().isCreated()).andReturn().getResponse(), "qrToken");
        cambiarPedidosDeInvitado(true, false);
        try {
            api.perform(get("/api/public/config")).andExpect(jsonPath("$.guestOrders").value(false));
            pedirComoInvitado("DEUNA").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP014"));
            // Quien no recibió la respuesta de un pedido hecho antes de apagarlos todavía recupera su QR y envía su captura.
            api.perform(conJson(post("/api/guest/orders"), pedido("DEUNA", hecho))).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.qrToken").value(qr));
            enviarCapturaDeInvitado(qr, captura(), transaccion()).andExpect(status().isOk());
            apartarConDeUna(clienteNuevo(), tienda, 1);
        } finally {
            cambiarPedidosDeInvitado(false, true);
        }
        pedirComoInvitado("DEUNA").andExpect(status().isCreated());
    }

    @Test
    void unEstudianteReclamaSuComprobanteRechazado() throws Exception {
        Dispositivo ana = clienteNuevo();
        String pedido = pagarConDeUna(ana, tienda, 1);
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

    private ResultActions apartar(Dispositivo quien, String clave) throws Exception {
        return api.perform(con(quien, conJson(post("/api/student/orders"), pedido("DEUNA", clave))));
    }

    private ResultActions pedir(Dispositivo quien, int cantidad) throws Exception {
        return api.perform(con(quien, conJson(post("/api/student/orders"), pedidoDeAgua(tienda, "DEUNA", cantidad, clave()))));
    }

    private ResultActions pedirComoInvitado(String pago) throws Exception {
        return api.perform(conJson(post("/api/guest/orders"), pedido(pago, clave())));
    }

    private ResultActions porValidar() throws Exception {
        return api.perform(con(admin, get("/api/admin/payments").param("size", "100"))).andExpect(status().isOk());
    }

    /** Como quien ya vio el aviso de que ese número no es el que escribió el cliente. */
    private ResultActions validar(String pedido, String referencia) throws Exception {
        return api.perform(con(admin, conJson(post("/api/admin/payments/{id}/validate", pedido),
                "{\"reference\":\"" + referencia + "\",\"confirmed\":true}")));
    }

    private ResultActions validarSinConfirmar(String pedido, String referencia) throws Exception {
        return api.perform(con(admin, conJson(post("/api/admin/payments/{id}/validate", pedido),
                "{\"reference\":\"" + referencia + "\"}")));
    }

    /** @param referencia el número de su propio pago, entre comillas, o null */
    private ResultActions corregir(Dispositivo quien, String pedido, String referencia) throws Exception {
        return api.perform(con(quien, conJson(post("/api/admin/payments/{id}/fix-validation", pedido),
                "{\"note\":\"Era el pago de otro\",\"reference\":" + referencia + "}")));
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
