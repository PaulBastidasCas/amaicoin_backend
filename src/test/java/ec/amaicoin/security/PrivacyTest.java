package ec.amaicoin.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.StoreTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** RF-PRI-01: eliminar los datos de quien lo pide sin perder la contabilidad. */
class PrivacyTest extends StoreTest {

    @Test
    void eliminarUnaCuentaBorraSusDatosYConservaSusPedidos() throws Exception {
        Dispositivo admin = administrador();
        Dispositivo ana = clienteConMonedas("2");
        String email = consultaComoPropietario("SELECT email FROM users WHERE id = '" + ana.usuario() + "'");
        String pedido = pedirEnEfectivo(ana, nuevaTienda(5), 1);
        api.perform(con(admin, get("/api/admin/privacy/{id}", ana.usuario()))).andExpect(status().isOk())
                .andExpect(jsonPath("$.openOrders").value(1)).andExpect(jsonPath("$.deunaOrders").value(0))
                .andExpect(jsonPath("$.storeCoinBalance").value(2.0));

        eliminar(admin, ana.usuario(), "otra@gmail.com", "Se le devolvió").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_MISMATCH"));
        eliminar(admin, ana.usuario(), email, "").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP013"));
        eliminar(admin, ana.usuario(), email, "Se le devolvió").andExpect(status().isNoContent());
        eliminar(admin, ana.usuario(), email, "Se le devolvió").andExpect(status().isNotFound());

        api.perform(con(admin, get("/api/admin/users/{id}", ana.usuario()))).andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedAt").isNotEmpty()).andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.email").value(containsString("@invalid.local")));
        assertThat(consultaComoPropietario("SELECT status FROM orders WHERE id = '" + pedido + "'")).isEqualTo("CANCELLED");

        // El JWT que tenía abierto ya no sirve para volver a guardar sus datos.
        api.perform(con(ana, conJson(put("/api/account/profile"), "{\"fullName\":\"Ana Prueba\"}")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP002"));
    }

    @Test
    void unPagoPorDeUnaSinResolverLoImpide() throws Exception {
        Dispositivo admin = administrador();
        Dispositivo ana = clienteNuevo();
        String email = consultaComoPropietario("SELECT email FROM users WHERE id = '" + ana.usuario() + "'");
        api.perform(conCaptura("/api/student/orders",
                        pedidoDeAgua(nuevaTienda(5), "DEUNA", 1, UUID.randomUUID().toString()), captura())
                .header("Authorization", "Bearer " + ana.jwt())).andExpect(status().isCreated());
        api.perform(con(admin, get("/api/admin/privacy/{id}", ana.usuario()))).andExpect(jsonPath("$.deunaOrders").value(1));
        eliminar(admin, ana.usuario(), email, null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP001"));
        eliminar(admin, admin.usuario(), email, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OWN_ACCOUNT"));
        eliminar(ana, ana.usuario(), email, null).andExpect(status().isForbidden());
    }

    private ResultActions eliminar(Dispositivo quien, UUID aQuien, String email, String nota) throws Exception {
        return api.perform(con(quien, conJson(post("/api/admin/privacy/{id}/anonymize", aQuien), "{\"email\":\"" + email
                + "\",\"balanceNote\":" + (nota == null ? "null" : "\"" + nota + "\"") + "}")));
    }
}
