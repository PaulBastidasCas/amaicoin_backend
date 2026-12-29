package ec.amaicoin.web;

import static org.assertj.core.api.Assertions.assertThat;

import ec.amaicoin.config.JwtConfig;
import ec.amaicoin.config.RateLimitProperties;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.ratelimit.UploadLimitFilter;
import ec.amaicoin.web.ratelimit.UserRateLimiter;
import jakarta.servlet.FilterChain;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.servlet.ModelAndView;

/** RNF-SEG-25: muchas capturas a la vez no deben llenar la memoria del servidor, ni una sola persona quitarles el sitio a todos. */
class UploadLimitFilterTest {

    private static final String FORMULARIO = "multipart/form-data; boundary=x";
    private static final String DE_ESTUDIANTE = "/api/student/orders/7b1f6e0e-0000-4000-8000-000000000001/receipt";
    private static final String DE_INVITADO = "/api/guest/orders/receipt";
    private static final UUID ANA = UUID.randomUUID();
    private static final UUID EVA = UUID.randomUUID();

    private UploadLimitFilter filtro = conLugares(2);

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    /** Dos lugares: uno para quien ingresó y otro para los demás. */
    @Test
    void sinLugarRespondeQueEstaOcupadoYDespuesSeLibera() throws Exception {
        int[] segunda = new int[1];
        assertThat(enviar(DE_INVITADO, FORMULARIO, "10.0.0.1", (peticion, respuesta) ->
                segunda[0] = invitado("10.0.0.2"))).isEqualTo(200);
        assertThat(segunda[0]).isEqualTo(503);
        assertThat(enviar(DE_INVITADO, "Multipart/Form-Data; boundary=x", "10.0.0.2", (peticion, respuesta) -> { })).isEqualTo(200);
    }

    /** Llenar los lugares de quien no tiene cuenta no le quita el suyo a un estudiante. */
    @Test
    void quienIngresoTieneSuPropioLugar() throws Exception {
        int[] estudiante = new int[1];
        enviar(DE_INVITADO, FORMULARIO, "10.0.0.1", (peticion, respuesta) -> estudiante[0] = estudiante(ANA));
        assertThat(estudiante[0]).isEqualTo(200);
    }

    /** Con 20 lugares, 10 son de quien ingresó: una cuenta usa 2, y su tercera captura no espera ni ocupa otro. */
    @Test
    void unaCuentaNoOcupaLosLugaresDeLasDemas() throws Exception {
        filtro = conLugares(20);
        int[] estados = new int[2];
        ingresar(ANA);
        assertThat(enviar(DE_ESTUDIANTE, FORMULARIO, "10.0.0.1", (peticion, respuesta) ->
                assertThat(sinLanzar(DE_ESTUDIANTE, FORMULARIO, "10.0.0.1", (otra, suya) -> {
                    estados[0] = estudiante(ANA);
                    estados[1] = estudiante(EVA);
                })).isEqualTo(200))).isEqualTo(200);
        assertThat(estados).containsExactly(503, 200);
        assertThat(estudiante(ANA)).isEqualTo(200);
    }

    /** De los 10 de quien no ingresó, una misma red usa 5. */
    @Test
    void unaRedNoOcupaLosLugaresDeLasDemas() throws Exception {
        filtro = conLugares(20);
        int[] estados = new int[2];
        anidar(5, () -> {
            estados[0] = invitado("10.0.0.1");
            estados[1] = invitado("10.0.0.2");
        });
        assertThat(estados).containsExactly(503, 200);
        assertThat(invitado("10.0.0.1")).isEqualTo(200);
    }

    /** El tope por hora se revisa antes de recibir el archivo: el servidor ni lo lee. */
    @Test
    void pasadoElTopePorHoraNoSeLeeLaCaptura() throws Exception {
        int[] leidas = new int[1];
        ingresar(ANA);
        for (int i = 0; i < 5; i++) {
            enviar(DE_ESTUDIANTE, FORMULARIO, "10.0.0.1", (peticion, respuesta) -> leidas[0]++);
        }
        assertThat(leidas[0]).isEqualTo(3);
        assertThat(estudiante(ANA)).isEqualTo(429);
        assertThat(estudiante(EVA)).isEqualTo(200);
    }

    @Test
    void dondeNoSeEsperaUnArchivoNiSeLee() throws Exception {
        assertThat(enviar("/api/guest/orders", FORMULARIO, "10.0.0.1", (peticion, respuesta) -> {
            throw new IllegalStateException("no debía seguir");
        })).isEqualTo(415);
    }

    @Test
    void loQueNoTraeArchivoNoEspera() throws Exception {
        int[] segunda = new int[1];
        enviar(DE_INVITADO, FORMULARIO, "10.0.0.1", (peticion, respuesta) ->
                segunda[0] = sinLanzar("/api/guest/orders", "application/json", "10.0.0.1", (otra, suya) -> { }));
        assertThat(segunda[0]).isEqualTo(200);
        assertThat(enviar("/api/guest/orders", null, "10.0.0.1", (peticion, respuesta) -> { })).isEqualTo(200);
    }

    /** Si la petición falla, su lugar también queda libre. */
    @Test
    void unErrorNoOcupaElLugar() throws Exception {
        try {
            enviar(DE_INVITADO, FORMULARIO, "10.0.0.1", (peticion, respuesta) -> {
                throw new IllegalStateException("se cayó");
            });
        } catch (IllegalStateException ex) {
            assertThat(ex).hasMessage("se cayó");
        }
        assertThat(invitado("10.0.0.1")).isEqualTo(200);
    }

    /** Envía tantas a la vez desde la misma red y, con todas en curso, hace lo demás. */
    private void anidar(int cuantas, Runnable mientras) throws Exception {
        if (cuantas == 0) {
            mientras.run();
            return;
        }
        assertThat(enviar(DE_INVITADO, FORMULARIO, "10.0.0.1", (peticion, respuesta) -> {
            try {
                anidar(cuantas - 1, mientras);
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        })).isEqualTo(200);
    }

    private int invitado(String ip) {
        SecurityContextHolder.clearContext();
        return sinLanzar(DE_INVITADO, FORMULARIO, ip, (peticion, respuesta) -> { });
    }

    private int estudiante(UUID quien) {
        ingresar(quien);
        return sinLanzar(DE_ESTUDIANTE, FORMULARIO, "10.0.0.1", (peticion, respuesta) -> { });
    }

    /** Para llamarlo dentro de otro envío, donde no se puede lanzar cualquier excepción. */
    private int sinLanzar(String ruta, String tipo, String ip, FilterChain mientras) {
        try {
            return enviar(ruta, tipo, ip, mientras);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private int enviar(String ruta, String tipo, String ip, FilterChain mientras) throws Exception {
        MockHttpServletRequest peticion = new MockHttpServletRequest("POST", ruta);
        peticion.setContentType(tipo);
        peticion.setRemoteAddr(ip);
        MockHttpServletResponse respuesta = new MockHttpServletResponse();
        filtro.doFilter(peticion, respuesta, mientras);
        return respuesta.getStatus();
    }

    /** Tres capturas por hora y cuenta. */
    private static UploadLimitFilter conLugares(int lugares) {
        RateLimitProperties limites = new RateLimitProperties(1, 1, 1, 1, 1, 1, 3, lugares);
        return new UploadLimitFilter(limites, new UserRateLimiter(limites), (peticion, respuesta, controlador, error) -> {
            respuesta.setStatus(((ApiException) error).getStatus().value());
            return new ModelAndView();
        }, Duration.ZERO);
    }

    private static void ingresar(UUID quien) {
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(Jwt.withTokenValue("x")
                .header("alg", "none").subject(quien.toString())
                .claim(JwtConfig.SESSION, UUID.randomUUID().toString()).build()));
    }
}
