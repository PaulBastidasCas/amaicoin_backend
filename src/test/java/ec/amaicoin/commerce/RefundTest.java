package ec.amaicoin.commerce;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.StoreTest;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** RF-PAG-03: lo que se cobró por DeUna y no se entregó. */
class RefundTest extends StoreTest {

    private Dispositivo admin;
    private String pedido;

    @BeforeEach
    void preparar() throws Exception {
        admin = administrador();
        pedido = pedirComoInvitado(nuevaTienda(5));
    }

    @Test
    void unPagoConfirmadoSeDevuelveUnaSolaVez() throws Exception {
        enviar("/api/admin/payments/{id}/validate", "{\"reference\":\"" + referencia() + "\"}").andExpect(status().isNoContent());
        devolver("DEUNA").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP001"));
        anular();
        pendientes().andExpect(jsonPath(suFila() + ".confirmed").value(hasItem(true)))
                .andExpect(jsonPath(suFila() + ".hasReceipt").value(hasItem(true)))
                .andExpect(jsonPath(suFila() + ".receiptImageUrl").isEmpty());

        // El dinero llegó: no se puede descartar.
        descartar().andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP001"));
        enviar("/api/admin/refunds/{id}", "{\"method\":\"DEUNA\",\"reference\":\" \"}").andExpect(status().isBadRequest());
        devolver("DEUNA").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        devolver("CASH").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP001"));
        pendientes().andExpect(jsonPath("$.items[*].orderId").value(not(hasItem(pedido))));
        api.perform(con(admin, get("/api/admin/reports/money/flow"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.concept == 'REEMBOLSO_PEDIDO' && @.amountUsd < 0)]").isNotEmpty());
    }

    @Test
    void siElDineroNuncaLlegoSeDescartaConUnaNota() throws Exception {
        anular();
        pendientes().andExpect(jsonPath(suFila() + ".confirmed").value(hasItem(false)));
        descartar().andExpect(status().isOk());
        pendientes().andExpect(jsonPath("$.items[*].orderId").value(not(hasItem(pedido))));
        api.perform(con(nuevoEstudiante(), get("/api/admin/refunds"))).andExpect(status().isForbidden());
    }

    private String suFila() {
        return "$.items[?(@.orderId == '" + pedido + "')]";
    }

    private static String referencia() {
        return "TX" + UUID.randomUUID().toString().substring(0, 13);
    }

    private ResultActions pendientes() throws Exception {
        return api.perform(con(admin, get("/api/admin/refunds").param("size", "100"))).andExpect(status().isOk());
    }

    private void anular() throws Exception {
        enviar("/api/vendor/orders/{id}/cancel", "{\"reason\":\"ADMIN\"}").andExpect(status().isOk());
    }

    private ResultActions devolver(String metodo) throws Exception {
        return enviar("/api/admin/refunds/{id}",
                "{\"method\":\"%s\",\"reference\":\"%s\"}".formatted(metodo, referencia()));
    }

    private ResultActions descartar() throws Exception {
        return enviar("/api/admin/refunds/{id}/missing", "{\"note\":\"No está en la cuenta\",\"fake\":false}");
    }

    private ResultActions enviar(String ruta, String datos) throws Exception {
        return api.perform(con(admin, conJson(post(ruta, pedido), datos)));
    }
}
