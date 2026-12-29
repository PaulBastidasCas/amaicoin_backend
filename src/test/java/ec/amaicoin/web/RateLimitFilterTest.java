package ec.amaicoin.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.DURATION;

import ec.amaicoin.config.RateLimitProperties;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.ratelimit.RateLimitFilter;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.ModelAndView;

/** RF-AUT-03.12: cada IP tiene sus propios límites, y el de los enlaces no gasta el de los ingresos. */
class RateLimitFilterTest {

    private final List<Duration> esperas = new ArrayList<>();
    private final RateLimitFilter filtro = new RateLimitFilter(new RateLimitProperties(3, 2, 1, 5, 1, 1, 1, 2),
            (peticion, respuesta, controlador, error) -> {
                ApiException rechazo = (ApiException) error;
                respuesta.setStatus(rechazo.getStatus().value());
                esperas.add(rechazo.getRetryAfter());
                return new ModelAndView();
            });

    @Test
    void pasadoElLimiteResponde429YCuandoVolver() throws Exception {
        for (int i = 0; i < 3; i++) {
            assertThat(llamar("/api/auth/login", "10.0.0.1").getStatus()).isEqualTo(200);
        }
        MockHttpServletResponse rechazo = llamar("/api/auth/login", "10.0.0.1");
        assertThat(rechazo.getStatus()).isEqualTo(429);
        assertThat(esperas).singleElement(DURATION).isBetween(Duration.ofSeconds(1), Duration.ofSeconds(20));
        // Otra IP, los enlaces y entrar con Google, que no tiene contraseña que adivinar, cuentan aparte.
        assertThat(llamar("/api/auth/google", "10.0.0.1").getStatus()).isEqualTo(200);
        assertThat(llamar("/api/auth/login", "10.0.0.2").getStatus()).isEqualTo(200);
        assertThat(llamar("/api/auth/links", "10.0.0.1").getStatus()).isEqualTo(200);
    }

    @Test
    void losEnlacesTienenElLimiteMasBajo() throws Exception {
        assertThat(llamar("/api/auth/register", "10.0.0.3").getStatus()).isEqualTo(200);
        assertThat(llamar("/api/auth/links", "10.0.0.3").getStatus()).isEqualTo(200);
        assertThat(llamar("/api/auth/register", "10.0.0.3").getStatus()).isEqualTo(429);
    }

    @Test
    void unInvitadoPideDeAPocoPeroConsultaCuandoQuiera() throws Exception {
        assertThat(llamar("/api/guest/orders", "10.0.0.5").getStatus()).isEqualTo(200);
        assertThat(llamar("/api/guest/orders", "10.0.0.5").getStatus()).isEqualTo(429);
        assertThat(llamar("/api/guest/orders/search", "10.0.0.5").getStatus()).isEqualTo(200);
    }

    /** Tres por cada pedido que admite: la señal falla y hay que repetirla. */
    @Test
    void lasCapturasDeInvitadoTienenSuPropioLimite() throws Exception {
        assertThat(llamar("/api/guest/orders", "10.0.0.9").getStatus()).isEqualTo(200);
        for (int i = 0; i < 3; i++) {
            assertThat(llamar("/api/guest/orders/receipt", "10.0.0.9").getStatus()).isEqualTo(200);
        }
        assertThat(llamar("/api/guest/orders/receipt", "10.0.0.9").getStatus()).isEqualTo(429);
    }

    /** RNF-SEG-08: es por IP y no por cuenta, porque toda la escuela puede salir por la misma. */
    @Test
    void renovarLaSesionYVerElCatalogoCompartenElLimiteGeneral() throws Exception {
        for (int i = 0; i < 4; i++) {
            assertThat(llamar("/api/auth/refresh", "10.0.0.6").getStatus()).isEqualTo(200);
        }
        assertThat(llamar("/api/public/catalog", "10.0.0.6").getStatus()).isEqualTo(200);
        assertThat(llamar("/api/auth/refresh", "10.0.0.6").getStatus()).isEqualTo(429);
        assertThat(llamar("/api/auth/refresh", "10.0.0.7").getStatus()).isEqualTo(200);
    }

    /** Consulta la base y no pide sesión: sin límite, cualquiera ocuparía sus conexiones. */
    @Test
    void laComprobacionDeSaludTambienTieneLimite() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertThat(llamar("/actuator/health", "10.0.0.8").getStatus()).isEqualTo(200);
        }
        assertThat(llamar("/actuator/health/liveness", "10.0.0.8").getStatus()).isEqualTo(429);
    }

    @Test
    void enIpv6SeCuentaLaRedYNoCadaDireccion() throws Exception {
        for (int i = 1; i <= 3; i++) {
            assertThat(llamar("/api/auth/login", "2001:db8:1:1::" + i).getStatus()).isEqualTo(200);
        }
        assertThat(llamar("/api/auth/login", "2001:db8:1:1:ffff::9").getStatus()).isEqualTo(429);
        assertThat(llamar("/api/auth/login", "2001:db8:1:2::1").getStatus()).isEqualTo(200);
    }

    @Test
    void lasRutasConJwtNoTienenEsteLimite() throws Exception {
        for (int i = 0; i < 20; i++) {
            assertThat(llamar("/api/student/orders", "10.0.0.4").getStatus()).isEqualTo(200);
        }
    }

    private MockHttpServletResponse llamar(String ruta, String ip) throws Exception {
        MockHttpServletRequest peticion = new MockHttpServletRequest("POST", ruta);
        peticion.setRemoteAddr(ip);
        MockHttpServletResponse respuesta = new MockHttpServletResponse();
        filtro.doFilter(peticion, respuesta, new MockFilterChain());
        return respuesta;
    }
}
