package ec.amaicoin.jobs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.files.FileStorage;
import ec.amaicoin.files.LocalStorage;
import ec.amaicoin.support.StoreTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Las tareas programadas, llamadas a mano. Repetirlas no cambia nada. */
class JobsTest extends StoreTest {

    @Autowired
    private ShiftJobs turnos;

    @Autowired
    private PurgeJobs limpieza;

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
}
