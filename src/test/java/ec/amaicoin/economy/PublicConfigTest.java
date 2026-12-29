package ec.amaicoin.economy;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.ApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** RF-PAG-01.13 y RF-PAG-02.6: a dónde transferir y qué reglas rigen, antes de pedir y sin sesión. */
class PublicConfigTest extends ApiTest {

    private Dispositivo admin;

    @BeforeEach
    void preparar() throws Exception {
        admin = administrador();
    }

    @Test
    void sinSesionSeVenLasReglas() throws Exception {
        api.perform(get("/api/public/config")).andExpect(status().isOk())
                .andExpect(jsonPath("$.limits.studentUnits").value(20)).andExpect(jsonPath("$.limits.guestUnits").value(10))
                .andExpect(jsonPath("$.cashPolicy.missedToSuspend").value(2))
                .andExpect(jsonPath("$.cashPolicy.suspensionDays").value(30))
                .andExpect(jsonPath("$.coinUsdValue").value(1.10)).andExpect(jsonPath("$.pinThresholdTc").value(5))
                .andExpect(jsonPath("$.guestOrders").value(true)).andExpect(jsonPath("$.passwordMinLength").value(10));
    }

    @Test
    void deUnaSeOfreceCuandoElAdministradorDiceADondeTransferir() throws Exception {
        api.perform(get("/api/public/config")).andExpect(jsonPath("$.deuna").doesNotExist());
        cambiar("deuna_phone", "", "12345").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP016"));
        cambiar("deuna_qr_url", "", "http://sin-cifrar.example/qr.png").andExpect(status().isBadRequest());
        cambiar("deuna_phone", "", " 0991234567 ").andExpect(status().isOk());
        cambiar("deuna_account_name", "", "AmaiCoin").andExpect(status().isOk());

        api.perform(get("/api/public/config")).andExpect(jsonPath("$.deuna.phone").value("0991234567"))
                .andExpect(jsonPath("$.deuna.accountName").value("AmaiCoin"))
                .andExpect(jsonPath("$.deuna.qrImageUrl").isEmpty());

        cambiar("deuna_phone", "0991234567", "").andExpect(status().isOk());
        cambiar("deuna_account_name", "AmaiCoin", "").andExpect(status().isOk());
        api.perform(get("/api/public/config")).andExpect(jsonPath("$.deuna").doesNotExist());
    }

    private ResultActions cambiar(String clave, String visto, String valor) throws Exception {
        return api.perform(con(admin, conJson(put("/api/admin/settings/{clave}", clave),
                "{\"value\":\"" + valor + "\",\"previousValue\":\"" + visto + "\"}")));
    }
}
