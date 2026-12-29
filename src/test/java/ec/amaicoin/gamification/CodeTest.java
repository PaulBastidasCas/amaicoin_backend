package ec.amaicoin.gamification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.StoreTest;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** RF-GAM-04: los códigos impresos se canjean una vez y no se pueden adivinar. */
class CodeTest extends StoreTest {

    @Test
    void seCanjeaUnaVezYSinImportarComoSeEscriba() throws Exception {
        Dispositivo admin = administrador();
        List<String> codigos = Pattern.compile("AMAI(-[A-Z2-9]{4}){2}").matcher(
                        lote(admin, "null", "0.5").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString())
                .results().map(codigo -> codigo.group()).toList();
        assertThat(codigos).hasSize(2);

        Dispositivo ana = clienteConMonedas("1");
        canjear(ana, codigos.get(0).toLowerCase().replace("-", " ")).andExpect(status().isOk())
                .andExpect(jsonPath("$.storeCoin").value(0.5));
        api.perform(con(ana, get("/api/student/wallet"))).andExpect(jsonPath("$.balance").value(1.5));
        canjear(clienteConMonedas("1"), codigos.get(0)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AP004"))
                .andExpect(jsonPath("$.detail").value("El código ya fue utilizado"));

        String id = consultaComoPropietario("SELECT id FROM physical_codes WHERE code = '" + codigos.get(1) + "'");
        api.perform(con(admin, conJson(put("/api/admin/codes/{id}", id), "{\"active\":false}"))).andExpect(status().isOk());
        canjear(ana, codigos.get(1)).andExpect(jsonPath("$.detail").value("El código está desactivado"));
        api.perform(con(admin, get("/api/admin/codes"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.id == '" + id + "')].code").isNotEmpty());
    }

    /** Un código con monedas es dinero: con un panel que quedó abierto se imprimía el que se quisiera. */
    @Test
    void crearCodigosConMonedasPideElPin() throws Exception {
        lote(administradorSinConfirmar(), "null", "5000").andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("AP018"));
        lote(administrador(), "null", "0.5").andExpect(status().isCreated());
    }

    @Test
    void unCodigoNoDaProductosFisicos() throws Exception {
        String agua = nuevaTienda(1).producto().toString();
        lote(administrador(), "\"" + agua + "\"", "null").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AP007"));
        lote(nuevoEstudiante(), "null", "0.5").andExpect(status().isForbidden());
    }

    @Test
    void probarMuchosCodigosSeguidosSeFrena() throws Exception {
        Dispositivo ana = clienteConMonedas("1");
        for (int i = 0; i < 20; i++) {
            canjear(ana, "NO-EXISTE-" + i).andExpect(status().isBadRequest());
        }
        canjear(ana, "NO-EXISTE").andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
        canjear(clienteConMonedas("1"), "NO-EXISTE").andExpect(status().isBadRequest());
    }

    private ResultActions lote(Dispositivo quien, String producto, String monedas) throws Exception {
        return api.perform(con(quien, conJson(post("/api/admin/codes"), """
                {"productId":%s,"storeCoin":%s,"count":2,"quantity":1,"maxRedemptions":1,"prefix":"AMAI"}"""
                .formatted(producto, monedas))));
    }

    private ResultActions canjear(Dispositivo quien, String codigo) throws Exception {
        return api.perform(con(quien, conJson(post("/api/student/codes/redeem"), "{\"code\":\"" + codigo + "\"}")));
    }
}
