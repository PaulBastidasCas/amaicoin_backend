package ec.amaicoin.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.config.JwtConfig;
import ec.amaicoin.config.RateLimitProperties;
import ec.amaicoin.db.channel.DbChannel;
import ec.amaicoin.support.ApiTest;
import ec.amaicoin.web.filter.ChannelFilter;
import ec.amaicoin.web.ratelimit.UploadLimitFilter;
import ec.amaicoin.web.ratelimit.UserRateLimiter;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.web.servlet.HandlerExceptionResolver;

/** RF-AUT-02.2, RNF-SEG-08, RNF-SEG-19 y RNF-SEG-25: rol de cada ruta, origen, cabeceras y canal de la base. */
class ApiSecurityTest extends ApiTest {

    @Autowired
    JwtEncoder encoder;

    /** El mismo que usa SecurityConfig para responder los rechazos de los filtros. */
    @Autowired
    @Qualifier("handlerExceptionResolver")
    HandlerExceptionResolver errores;

    @Test
    void sinIngresarSoloSeLlegaALoPublico() throws Exception {
        for (String ruta : List.of("/api/account/sessions", "/api/student/orders", "/api/vendor/orders", "/api/admin/users",
                "/otra")) {
            api.perform(get(ruta)).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
        api.perform(get("/api/public/no-existe")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void cadaRolEntraSoloASusRutas() throws Exception {
        comprobar("STUDENT", "/api/student/no-existe", 404);
        comprobar("STUDENT", "/api/vendor/no-existe", 403);
        comprobar("STUDENT", "/api/admin/no-existe", 403);
        comprobar("VENDOR", "/api/student/no-existe", 403);
        comprobar("VENDOR", "/api/vendor/no-existe", 404);
        comprobar("VENDOR", "/api/admin/no-existe", 403);
        comprobar("ADMIN", "/api/student/no-existe", 403);
        comprobar("ADMIN", "/api/vendor/no-existe", 404);
        comprobar("ADMIN", "/api/admin/no-existe", 404);
        comprobar("ADMIN", "/otra", 403);
    }

    @Test
    void unJwtVencidoODeOtraApiNoSirve() throws Exception {
        String vencido = jwt("STUDENT", JwtConfig.AUDIENCE, Instant.now().minusSeconds(3600));
        String deOtra = jwt("STUDENT", "otra-api", Instant.now());
        for (String token : List.of(vencido, deOtra, "inventado")) {
            api.perform(get("/api/account/sessions").header("Authorization", "Bearer " + token))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
        // En las rutas públicas no estorba: es el que tiene la PWA cuando pide renovarlo.
        api.perform(get("/api/public/no-existe").header("Authorization", "Bearer " + vencido))
                .andExpect(status().isNotFound());
    }

    /** Con un solo lugar para quien no ingresó, la segunda captura no entra y la respuesta dice en cuántos segundos volver. */
    @Test
    void siNoHayLugarParaOtraCapturaDiceCuandoVolver() throws Exception {
        UploadLimitFilter filtro = new UploadLimitFilter(new RateLimitProperties(1, 1, 1, 1, 1, 1, 1, 2),
                new UserRateLimiter(new RateLimitProperties(1, 1, 1, 1, 1, 1, 1, 2)), errores, Duration.ZERO);
        MockHttpServletResponse rechazo = new MockHttpServletResponse();
        filtro.doFilter(envioDeCaptura(), new MockHttpServletResponse(),
                (peticion, respuesta) -> filtro.doFilter(envioDeCaptura(), rechazo, (otra, suya) -> { }));
        assertThat(rechazo.getStatus()).isEqualTo(503);
        assertThat(rechazo.getHeader("Retry-After")).isEqualTo("6");
        assertThat(rechazo.getContentAsString()).contains("\"code\":\"BUSY\"");
    }

    @Test
    void lasRespuestasLlevanLasCabecerasDeSeguridad() throws Exception {
        api.perform(get("/api/public/no-existe").secure(true))
                .andExpect(header().exists("Strict-Transport-Security"))
                .andExpect(header().string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"));
    }

    @Test
    void soloLaPwaPuedeLlamarDesdeElNavegador() throws Exception {
        api.perform(options("/api/auth/refresh").header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", CABECERA))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
        api.perform(options("/api/auth/refresh").header("Origin", "https://otra.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
    }

    @Test
    void elCanalDeLaBaseDependeDeLaRutaYDelRol() throws Exception {
        assertThat(canal("/api/public/catalog", null)).isEqualTo(DbChannel.COMMON);
        assertThat(canal("/api/student/orders", "ROLE_STUDENT")).isEqualTo(DbChannel.COMMON);
        assertThat(canal("/api/vendor/orders", "ROLE_VENDOR")).isEqualTo(DbChannel.COMMON);
        assertThat(canal("/api/vendor/orders", "ROLE_ADMIN")).isEqualTo(DbChannel.ADMIN);
        assertThat(canal("/api/auth/google", null)).isEqualTo(DbChannel.ADMIN);
        assertThat(canal("/api/account/sessions", "ROLE_STUDENT")).isEqualTo(DbChannel.ADMIN);
        assertThat(canal("/api/admin/users", "ROLE_ADMIN")).isEqualTo(DbChannel.ADMIN);
        assertThat(DbChannel.current()).isEqualTo(DbChannel.COMMON);
    }

    private void comprobar(String rol, String ruta, int esperado) throws Exception {
        api.perform(get(ruta).header("Authorization", "Bearer " + jwt(rol, JwtConfig.AUDIENCE, Instant.now())))
                .andExpect(status().is(esperado));
    }

    private String jwt(String rol, String audiencia, Instant emitido) {
        return encoder.encode(JwtEncoderParameters.from(JwtClaimsSet.builder()
                .issuer(JwtConfig.ISSUER).audience(List.of(audiencia)).subject(UUID.randomUUID().toString())
                .claim(JwtConfig.ROLE, rol).claim(JwtConfig.SESSION, UUID.randomUUID().toString())
                .issuedAt(emitido).expiresAt(emitido.plusSeconds(900)).build())).getTokenValue();
    }

    private static DbChannel canal(String ruta, String rol) throws Exception {
        if (rol == null) {
            SecurityContextHolder.clearContext();
        } else {
            SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("x", null, rol));
        }
        AtomicReference<DbChannel> elegido = new AtomicReference<>();
        new ChannelFilter().doFilter(new MockHttpServletRequest("GET", ruta), new MockHttpServletResponse(),
                (peticion, respuesta) -> elegido.set(DbChannel.current()));
        return elegido.get();
    }

    private static MockHttpServletRequest envioDeCaptura() {
        MockHttpServletRequest peticion = new MockHttpServletRequest("POST", "/api/guest/orders/receipt");
        peticion.setContentType("multipart/form-data; boundary=x");
        return peticion;
    }
}
