package ec.amaicoin.monitor;

import static org.assertj.core.api.Assertions.assertThat;

import ec.amaicoin.config.AlertProperties;
import ec.amaicoin.mail.MailMessage;
import ec.amaicoin.mail.alert.OperationsAlert;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** RNF-REN-01 y RNF-DIS-05: si la API responde lento o falla, alguien se entera sin estar mirando. */
class ApiHealthReportTest {

    private final List<MailMessage> enviados = new ArrayList<>();
    private final RequestMeter medidor = new RequestMeter();
    private final ApiHealthReport informe =
            new ApiHealthReport(medidor, new OperationsAlert(enviados::add, new AlertProperties("jefe@example.com")));

    @Test
    void siTodoVaBienNoAvisaYElSiguienteEmpiezaDeCero() {
        atender(196, 80, 200);
        atender(4, 900, 200);                                    // 1 de cada 50: puede pasar
        informe.report();
        assertThat(enviados).isEmpty();
        assertThat(medidor.takeSummary()).isEqualTo(new RequestMeter.RequestSummary(0, 0, 0, 0));
    }

    @Test
    void siMuchasTardanDeMasAvisa() {
        atender(180, 80, 200);
        atender(20, 900, 200);
        informe.report();
        assertThat(enviados).singleElement().satisfies(correo -> {
            assertThat(correo.subject()).isEqualTo("AmaiCoin: La API responde lento");
            assertThat(correo.html()).contains("200 peticiones en 5 minutos: 20 pasaron de 350 ms", "900 ms");
        });
    }

    @Test
    void siFallanAvisaPeroUnRechazoNoEsUnaFalla() {
        atender(500, 80, 409);
        informe.report();
        assertThat(enviados).isEmpty();
        atender(500, 80, 200);
        atender(6, 80, 503);
        informe.report();
        assertThat(enviados).singleElement().satisfies(correo ->
                assertThat(correo.subject()).isEqualTo("AmaiCoin: La API está fallando"));
    }

    @Test
    void conPocasPeticionesNoAvisa() {
        atender(10, 5_000, 200);
        informe.report();
        assertThat(enviados).isEmpty();
    }

    /** Lo que tarda un archivo depende de la señal del teléfono, y la comprobación de salud no es de nadie. */
    @Test
    void cuentaLasPeticionesALaApiPeroNoLosArchivos() throws Exception {
        RequestMeterFilter filtro = new RequestMeterFilter(medidor);
        for (String ruta : List.of("/api/public/catalog", "/actuator/health", "/api/guest/orders/receipt")) {
            MockHttpServletRequest peticion = new MockHttpServletRequest("POST", ruta);
            peticion.setContentType(ruta.endsWith("receipt") ? "multipart/form-data; boundary=x" : "application/json");
            filtro.doFilter(peticion, new MockHttpServletResponse(), (otra, respuesta) -> { });
        }
        assertThat(medidor.takeSummary().total()).isEqualTo(1);
    }

    private void atender(int cuantas, long milisegundos, int estado) {
        for (int i = 0; i < cuantas; i++) {
            medidor.record(milisegundos, estado);
        }
    }
}
