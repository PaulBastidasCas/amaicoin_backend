package ec.amaicoin.support;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** Llama a la API completa, con los filtros de seguridad, como lo hará la PWA. */
public abstract class ApiTest extends DatabaseTest {

    protected static final String COOKIE = "__Secure-amaicoin_refresh";
    protected static final String CABECERA = "X-AmaiCoin-Client";
    protected static final String PIN_DEL_ADMIN = "482615";

    /** Lo que la PWA guarda después de ingresar o renovar. */
    protected record Dispositivo(String jwt, Cookie cookie, UUID usuario) {
    }

    @Autowired
    private WebApplicationContext contexto;

    protected MockMvc api;

    @BeforeEach
    void prepararApi() {
        SecurityContextHolder.clearContext();
        api = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
    }

    @AfterEach
    void limpiarSesion() {
        SecurityContextHolder.clearContext();
    }

    protected static MockHttpServletRequestBuilder ingresoConGoogle(String idToken) {
        return post("/api/auth/google").contentType(MediaType.APPLICATION_JSON).content("{\"idToken\":\"" + idToken + "\"}");
    }

    protected Dispositivo ingresar(String sub, String email) throws Exception {
        return dispositivo(api.perform(ingresoConGoogle(FakeGoogle.idToken(sub, email)))
                .andExpect(status().isOk()).andReturn().getResponse());
    }

    /** Un estudiante nuevo, con su primera sesión. */
    protected Dispositivo nuevoEstudiante() throws Exception {
        String unico = UUID.randomUUID().toString();
        return ingresar(unico, unico + "@gmail.com");
    }

    /** Con su PIN confirmado en esta sesión: lo piden los cambios que mueven dinero o dan permisos. */
    protected Dispositivo administrador() throws Exception {
        Dispositivo admin = administradorSinConfirmar();
        if (confirmarPin(admin, PIN_DEL_ADMIN).andReturn().getResponse().getStatus() == 428) {      // todavía no lo crea
            definirPin(admin, PIN_DEL_ADMIN).andExpect(status().isNoContent());
            confirmarPin(admin, PIN_DEL_ADMIN).andExpect(status().isOk());
        }
        return admin;
    }

    /** Recién ingresado, pero sin escribir su PIN. */
    protected Dispositivo administradorSinConfirmar() throws Exception {
        return ingresar("google-del-admin", "admin.prueba@gmail.com");
    }

    protected ResultActions definirPin(Dispositivo quien, String pin) throws Exception {
        return api.perform(con(quien, conJson(put("/api/account/pin"), "{\"pin\":\"" + pin + "\"}")));
    }

    protected ResultActions confirmarPin(Dispositivo quien, String pin) throws Exception {
        return api.perform(con(quien, conJson(post("/api/account/pin/confirm"), "{\"pin\":\"" + pin + "\"}")));
    }

    protected static MockHttpServletRequestBuilder conJson(MockHttpServletRequestBuilder peticion, String json) {
        return peticion.contentType(MediaType.APPLICATION_JSON).content(json);
    }

    protected static MockHttpServletRequestBuilder renovacion(Cookie cookie) {
        return post("/api/auth/refresh").cookie(cookie).header(CABECERA, "pwa");
    }

    protected static MockHttpServletRequestBuilder con(Dispositivo dispositivo, MockHttpServletRequestBuilder peticion) {
        return peticion.header("Authorization", "Bearer " + dispositivo.jwt());
    }

    protected static Dispositivo dispositivo(MockHttpServletResponse respuesta) throws Exception {
        return new Dispositivo(valor(respuesta, "accessToken"), respuesta.getCookie(COOKIE),
                UUID.fromString(valor(respuesta, "id")));
    }

    /** El primer valor de texto que tenga ese campo en la respuesta. */
    protected static String valor(MockHttpServletResponse respuesta, String campo) throws Exception {
        Matcher texto = Pattern.compile("\"" + campo + "\"\\s*:\\s*\"([^\"]+)\"").matcher(respuesta.getContentAsString());
        if (!texto.find()) {
            throw new AssertionError("La respuesta no trae " + campo);
        }
        return texto.group(1);
    }
}
