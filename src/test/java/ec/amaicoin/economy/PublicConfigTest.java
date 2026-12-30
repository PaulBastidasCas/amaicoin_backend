package ec.amaicoin.economy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.mail.MailMessage;
import ec.amaicoin.support.CorreosDePrueba;
import ec.amaicoin.support.StoreTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** RF-PAG-01.13 y RF-PAG-02.6: a dónde transferir y qué reglas rigen, antes de pedir y sin sesión. */
class PublicConfigTest extends StoreTest {

    private static final String CORREO_DEL_ADMIN = "admin.prueba@gmail.com";

    @Autowired
    private CorreosDePrueba correos;

    private Dispositivo admin;

    @BeforeEach
    void preparar() throws Exception {
        admin = administrador();
    }

    @Test
    void sinSesionSeVenLasReglas() throws Exception {
        api.perform(get("/api/public/config")).andExpect(status().isOk())
                .andExpect(jsonPath("$.limits.studentUnits").value(20)).andExpect(jsonPath("$.limits.guestUnits").value(3))
                .andExpect(jsonPath("$.limits.newAccountUnits").value(3))
                .andExpect(jsonPath("$.limits.orderWindowMinutes").value(60))
                .andExpect(jsonPath("$.limits.deunaHoldMinutes").value(10))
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
        avisos(4);
    }

    /** Cambiar esa cuenta desvía el dinero de todos: no basta un panel que quedó abierto, y se avisa. */
    @Test
    void cambiarLaCuentaQueRecibeLosPagosPideIngresarOtraVezYSeAvisa() throws Exception {
        sinReglas("WITH viejos AS (UPDATE login_attempts SET created_at = created_at - interval '1 hour'"
                + " WHERE user_id = ? RETURNING id) SELECT count(*) FROM viejos", admin.usuario());
        cambiar("deuna_phone", "", "0999999999").andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("AP018"));
        assertThat(correos.sinMas(CORREO_DEL_ADMIN)).isTrue();

        admin = administrador();
        cambiar("deuna_phone", "", "0991234567").andExpect(status().isOk());
        MailMessage aviso = correos.siguiente(CORREO_DEL_ADMIN);
        assertThat(aviso.subject()).contains("recibe los pagos");
        assertThat(aviso.html()).contains("cambió el celular", "0991234567");
        cambiar("deuna_phone", "0991234567", "0991234567").andExpect(status().isOk());       // sin cambios, sin aviso
        cambiar("deuna_phone", "0991234567", "").andExpect(status().isOk());
        avisos(1);
        assertThat(correos.sinMas(CORREO_DEL_ADMIN)).isTrue();
    }

    /** Recoge los que ya debían llegar: el buzón es el mismo para todas las pruebas. */
    private void avisos(int cuantos) throws InterruptedException {
        for (int i = 0; i < cuantos; i++) {
            assertThat(correos.siguiente(CORREO_DEL_ADMIN).tag()).isEqualTo("payment-account");
        }
    }

    private ResultActions cambiar(String clave, String visto, String valor) throws Exception {
        return api.perform(con(admin, conJson(put("/api/admin/settings/{clave}", clave),
                "{\"value\":\"" + valor + "\",\"previousValue\":\"" + visto + "\"}")));
    }
}
