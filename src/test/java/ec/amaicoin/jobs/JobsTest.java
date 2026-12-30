package ec.amaicoin.jobs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.files.FileStorage;
import ec.amaicoin.files.LocalStorage;
import ec.amaicoin.mail.MailMessage;
import ec.amaicoin.support.CorreosDePrueba;
import ec.amaicoin.support.StoreTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Las tareas programadas, llamadas a mano. Repetirlas no cambia nada. */
class JobsTest extends StoreTest {

    @Autowired
    private ShiftJobs turnos;

    @Autowired
    private PurgeJobs limpieza;

    @Autowired
    private ReceiptJobs capturas;

    @Autowired
    private CorreosDePrueba correos;

    @Autowired
    private FileStorage archivos;

    @Test
    void siNadieAbrioLaCajaElPedidoSeAnulaSinFalta() throws Exception {
        Tienda tienda = tiendaAbierta(5);
        Dispositivo ana = clienteNuevo();
        String pedido = pedirEnEfectivo(ana, tienda, 1);
        turnos.closeFinishedShifts();
        api.perform(con(ana, get("/api/student/orders/{id}", pedido))).andExpect(jsonPath("$.status").value("PENDING_CASH"));

        envejecer(pedido, "pickup_until = now() - interval '1 minute'");
        turnos.closeFinishedShifts();
        turnos.closeFinishedShifts();
        api.perform(con(ana, get("/api/student/orders/{id}", pedido))).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("NO_SERVICE"));
    }

    /** RF-TUR-01.12: sus monedas vuelven, pero tuvo el producto guardado y no fue. */
    @Test
    void loPagadoConTiendaCoinYNoRetiradoEsUnaFalta() throws Exception {
        Tienda tienda = tiendaAbierta(5);
        abrirCaja(tienda);
        Dispositivo ana = clienteConMonedas("2");
        String datos = pedidoDeAgua(tienda, "STORE_COIN", 1, UUID.randomUUID().toString())
                .replace("\"unitPrice\":0.75", "\"unitCoins\":0.681818");
        String pedido = valor(api.perform(con(ana, conJson(post("/api/student/orders"), datos)))
                .andExpect(status().isCreated()).andReturn().getResponse(), "id");
        envejecer(pedido, "pickup_until = now() - interval '1 minute'");
        turnos.closeFinishedShifts();
        turnos.closeFinishedShifts();
        api.perform(con(ana, get("/api/student/orders/{id}", pedido))).andExpect(jsonPath("$.status").value("ABANDONED"));
        assertThat(consultaComoPropietario("SELECT balance = 2 AND fn_missed_pickups(user_id) = 1 FROM coin_balances WHERE user_id = '"
                + ana.usuario() + "'")).isEqualTo("t");
    }

    /** RF-PAG-01.17: quien aparta y no paga suelta el producto. A quien ya envió su captura no se le toca. */
    @Test
    void sinCapturaElPedidoSeSuelta() throws Exception {
        Tienda tienda = nuevaTienda(5);
        Dispositivo ana = clienteNuevo();
        String sinPagar = apartarConDeUna(ana, tienda, 1);
        String pagado = pagarConDeUna(ana, tienda, 1);
        capturas.expireHolds();
        api.perform(con(ana, get("/api/student/orders/{id}", sinPagar)))
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"));

        envejecer(sinPagar, "receipt_due_at = now() - interval '1 minute'");
        envejecer(pagado, "receipt_due_at = now() - interval '1 minute'");
        capturas.expireHolds();
        capturas.expireHolds();
        api.perform(con(ana, get("/api/student/orders/{id}", sinPagar))).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.receiptDueAt").isEmpty());
        api.perform(con(ana, get("/api/student/orders/{id}", pagado)))
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"));
        assertThat(consultaComoPropietario("SELECT stock FROM cart_inventory WHERE cart_id = '" + tienda.carrito() + "'"))
                .isEqualTo("4");
    }

    /** RF-PAG-01.20: con el turno encima y una captura esperando, llega un correo, y no otro hasta dentro de una hora. */
    @Test
    void siUnaCapturaEsperaMuchoSeAvisaAlAdministrador() throws Exception {
        String pedido = pagarConDeUna(clienteNuevo(), tiendaAbierta(5), 1);
        envejecer(pedido, "receipt_sent_at = now() - interval '30 minutes'");
        capturas.alertWaiting();
        MailMessage aviso = correos.siguiente("admin.prueba@gmail.com");
        assertThat(aviso.tag()).isEqualTo("waiting-receipts");
        assertThat(aviso.subject()).contains("por validar");
        capturas.alertWaiting();
        assertThat(correos.sinMas("admin.prueba@gmail.com")).isTrue();
    }

    /** RF-TUR-02.9: nadie se daba cuenta de una caja olvidada. */
    @Test
    void deUnaCajaSinCerrarSeAvisa() throws Exception {
        Tienda tienda = tiendaAbierta(5);
        entregarEnElCarrito(tienda, pedirEnEfectivo(clienteNuevo(), tienda, 1));
        sinReglas("UPDATE cash_sessions SET service_date = service_date - 1 WHERE schedule_id = ? RETURNING id", tienda.turno());
        turnos.alertForgottenCashSessions();
        MailMessage aviso = correos.siguiente("alertas@example.com");
        assertThat(aviso.subject()).contains("cajas sin cerrar");
        assertThat(aviso.html()).contains("Carrito de prueba");
        sinReglas("UPDATE cash_sessions SET service_date = service_date + 1 WHERE schedule_id = ? RETURNING id", tienda.turno());
    }

    @Test
    void laCapturaSeBorraAlVencerSuPlazo() throws Exception {
        String pedido = pedirComoInvitado(nuevaTienda(5));
        api.perform(con(administrador(), conJson(post("/api/admin/payments/{id}/reject", pedido), "{\"fake\":false}")))
                .andExpect(status().isNoContent());
        int antes = ((LocalStorage) archivos).count();
        limpieza.purgeReceipts();
        assertThat(((LocalStorage) archivos).count()).isEqualTo(antes);

        envejecer(pedido, "cancelled_at = now() - interval '200 days'");
        limpieza.purgeReceipts();
        assertThat(((LocalStorage) archivos).count()).isEqualTo(antes - 1);
        assertThat(consultaComoPropietario("SELECT receipt_image_url IS NULL AND receipt_purged_at IS NOT NULL"
                + " AND receipt_sha256 IS NOT NULL FROM orders WHERE id = '" + pedido + "'")).isEqualTo("t");
    }

    @Test
    void losDatosDeSeguridadViejosSeBorranSinTocarLosActuales() throws Exception {
        Dispositivo ana = nuevoEstudiante();
        limpieza.purgeSecurityData();
        api.perform(con(ana, get("/api/student/orders"))).andExpect(status().isOk());
        api.perform(renovacion(ana.cookie())).andExpect(status().isOk());
    }

    /** RNF-PRV-06: más filas que un lote, y una cuenta que nadie confirmó. */
    @Test
    void loVencidoSeBorraEnVariosLotes() throws Exception {
        String correo = "pendiente." + UUID.randomUUID() + "@example.com";
        api.perform(conJson(post("/api/auth/register"), "{\"email\":\"" + correo + "\",\"fullName\":\"Ana Prueba\"}"))
                .andExpect(status().isAccepted());
        sinReglas("UPDATE auth_tokens t SET created_at = t.created_at - interval '9 days', expires_at = t.expires_at - interval '9 days'"
                + " FROM users u WHERE u.id = t.user_id AND u.email = ? RETURNING t.id", correo);
        String cuenta = consultaComoPropietario("SELECT id FROM users WHERE email = '" + correo + "'");
        sinReglas("UPDATE users SET created_at = now() - interval '9 days' WHERE id = ?::uuid RETURNING id", cuenta);
        sinReglas("WITH viejos AS (INSERT INTO login_attempts (email_hash, method, success, failure_reason, created_at)"
                + " SELECT repeat('a', 64), 'PASSWORD', FALSE, 'BAD_PASSWORD', now() - interval '91 days'"
                + " FROM generate_series(1, 4500) RETURNING 1) SELECT count(*) FROM viejos");

        limpieza.purgeSecurityData();
        limpieza.purgeUnverifiedAccounts();
        assertThat(consultaComoPropietario("SELECT count(*) FROM login_attempts WHERE email_hash = repeat('a', 64)")).isEqualTo("0");
        assertThat(consultaComoPropietario("SELECT full_name FROM users WHERE id = '" + cuenta + "'"))
                .isEqualTo("Usuario eliminado");
    }
}
