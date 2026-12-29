package ec.amaicoin.web;

import static org.assertj.core.api.Assertions.assertThat;

import ec.amaicoin.config.JwtConfig;
import ec.amaicoin.config.RateLimitProperties;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.ratelimit.UploadLimitFilter;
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

/** RNF-SEG-25: muchas capturas a la vez no deben llenar la memoria del servidor. */
class UploadLimitFilterTest {

    /** Dos lugares: uno para quien ingresó y otro para los demás. */
    private final UploadLimitFilter filtro = new UploadLimitFilter(new RateLimitProperties(1, 1, 1, 1, 1, 1, 1, 2),
            (peticion, respuesta, controlador, error) -> {
                respuesta.setStatus(((ApiException) error).getStatus().value());
                return new ModelAndView();
            }, Duration.ZERO);

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void sinLugarRespondeQueEstaOcupadoYDespuesSeLibera() throws Exception {
        int[] segunda = new int[1];
        assertThat(enviar("multipart/form-data; boundary=x", (peticion, respuesta) ->
                segunda[0] = enviarOtra("multipart/form-data; boundary=x"))).isEqualTo(200);
        assertThat(segunda[0]).isEqualTo(503);
        assertThat(enviarOtra("Multipart/Form-Data; boundary=x")).isEqualTo(200);
    }

    /** Llenar los lugares de quien no tiene cuenta no le quita el suyo a un estudiante. */
    @Test
    void quienIngresoTieneSuPropioLugar() throws Exception {
        int[] estudiante = new int[1];
        enviar("multipart/form-data; boundary=x", (peticion, respuesta) -> {
            ingresar();
            estudiante[0] = enviarOtra("multipart/form-data; boundary=x");
        });
        assertThat(estudiante[0]).isEqualTo(200);
    }

    @Test
    void loQueNoTraeArchivoNoEspera() throws Exception {
        int[] segunda = new int[1];
        enviar("multipart/form-data; boundary=x", (peticion, respuesta) -> segunda[0] = enviarOtra("application/json"));
        assertThat(segunda[0]).isEqualTo(200);
        assertThat(enviarOtra(null)).isEqualTo(200);
    }

    /** Si la petición falla, su lugar también queda libre. */
    @Test
    void unErrorNoOcupaElLugar() throws Exception {
        try {
            enviar("multipart/form-data; boundary=x", (peticion, respuesta) -> {
                throw new IllegalStateException("se cayó");
            });
        } catch (IllegalStateException ex) {
            assertThat(ex).hasMessage("se cayó");
        }
        assertThat(enviarOtra("multipart/form-data; boundary=x")).isEqualTo(200);
    }

    private int enviarOtra(String tipo) {
        try {
            return enviar(tipo, (peticion, respuesta) -> { });
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private int enviar(String tipo, FilterChain mientras) throws Exception {
        MockHttpServletRequest peticion = new MockHttpServletRequest("POST", "/api/guest/orders");
        peticion.setContentType(tipo);
        MockHttpServletResponse respuesta = new MockHttpServletResponse();
        filtro.doFilter(peticion, respuesta, mientras);
        return respuesta.getStatus();
    }

    private static void ingresar() {
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(Jwt.withTokenValue("x")
                .header("alg", "none").subject(UUID.randomUUID().toString())
                .claim(JwtConfig.SESSION, UUID.randomUUID().toString()).build()));
    }
}
