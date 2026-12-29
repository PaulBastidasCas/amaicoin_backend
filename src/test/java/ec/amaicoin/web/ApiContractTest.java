package ec.amaicoin.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.config.WebProperties;
import ec.amaicoin.support.ApiTest;
import jakarta.validation.constraints.Digits;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.MethodParameter;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.json.JsonMapper;

/** Lo que la API responde a una petición mal hecha (RNF-INT-05 y RNF-USA-04) y lo que no acepta de nadie (RNF-SEG-07). */
class ApiContractTest extends ApiTest {

    private static final int LIMITE_DEL_JSON = 256 * 1024;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping rutas;

    @Autowired
    private JsonMapper json;

    @Test
    void unDatoMalEnviadoSeNombraYSeExplicaEnEspanol() throws Exception {
        invalido(api.perform(get("/api/public/catalog")), "locationId", "es obligatorio");
        invalido(api.perform(get("/api/public/catalog").param("locationId", "x")), "locationId", "no tiene un valor válido");
        invalido(enviarEnlace("{\"email\":\"ana@gmail.com\",\"purpose\":\"OTRO\"}"), "purpose", "no tiene un valor válido");
        invalido(api.perform(con(nuevoEstudiante(), conJson(post("/api/student/orders"),
                "{\"items\":[{\"quantity\":1},{\"quantity\":1.5}]}"))), "items[1].quantity", "no tiene un valor válido");
        invalido(enviarEnlace("{\"email\":\"\",\"purpose\":\"PASSWORD_RESET\"}"), "email", "no debe estar vacío");
        enviarEnlace("{\"email\":").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.detail").value("Revisa los datos que enviaste"));
    }

    @Test
    void losErroresDeSpringTambienVanEnEspanol() throws Exception {
        api.perform(get("/api/public/no-existe")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.detail").value("Esa dirección no existe"));
        api.perform(delete("/api/auth/login")).andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"))
                .andExpect(jsonPath("$.detail").value("Esa dirección no admite esta operación"));
        api.perform(post("/api/auth/login").contentType("text/plain").content("hola"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.detail").value("La API no usa ese formato de datos"));
    }

    /**
     * Hasta la versión 42.7.14, el driver de PostgreSQL tardaba minutos en guardar 1e-999999999 (CVE-2026-134847). La que usa
     * el proyecto ya lo corrige; con el tope, el dato se rechaza antes de llegar al driver y con el nombre del campo.
     */
    @Test
    void ningunNumeroDecimalLlegaSinTope() throws Exception {
        api.perform(con(nuevoEstudiante(), conJson(put("/api/student/character"),
                        "{\"productId\":\"00000000-0000-0000-0000-000000000000\",\"priceTc\":1e-999999999}")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("priceTc"));

        Set<String> sinTope = new TreeSet<>();
        rutas.getHandlerMethods().values().forEach(metodo -> {
            for (MethodParameter parametro : metodo.getMethodParameters()) {
                if (parametro.hasParameterAnnotation(RequestBody.class) || parametro.hasParameterAnnotation(RequestPart.class)) {
                    revisar(parametro.getGenericParameterType(), sinTope, new HashSet<>());
                }
            }
        });
        assertThat(sinTope).isEmpty();
    }

    @Test
    void unJsonEnormeNoSeLeeYUnaPaginaImposibleSeAcota() throws Exception {
        assertThat(json.tokenStreamFactory().streamReadConstraints().getMaxDocumentLength()).isEqualTo(LIMITE_DEL_JSON);
        api.perform(con(nuevoEstudiante(), get("/api/student/orders").param("page", String.valueOf(Integer.MAX_VALUE))
                        .param("size", "100"))).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
    }

    /** Se enciende solo en desarrollo: {@link OpenApiTest}. */
    @Test
    void laDescripcionDeLaApiNoSePublica() throws Exception {
        api.perform(get("/v3/api-docs")).andExpect(status().isUnauthorized());
        api.perform(get("/swagger-ui/index.html")).andExpect(status().isUnauthorized());
    }

    @Test
    void laDireccionDeLaPwaSeCorrigeOSeRechazaAlArrancar() {
        WebProperties web = new WebProperties("https://app.amaicoin.ec/", List.of("https://app.amaicoin.ec/"));
        assertThat(web.publicUrl()).isEqualTo("https://app.amaicoin.ec");
        assertThat(web.allowedOrigins()).containsExactly("https://app.amaicoin.ec");
        for (String malo : List.of("*", "app.amaicoin.ec", "https://app.amaicoin.ec/inicio", "https://*.amaicoin.ec")) {
            assertThatThrownBy(() -> new WebProperties("https://app.amaicoin.ec", List.of(malo)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("CORS_ALLOWED_ORIGINS");
        }
    }

    private ResultActions enviarEnlace(String datos) throws Exception {
        return api.perform(conJson(post("/api/auth/links"), datos).header("Accept-Language", "en"));
    }

    private static void invalido(ResultActions respuesta, String campo, String mensaje) throws Exception {
        respuesta.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.detail").value("Revisa los datos que enviaste"))
                .andExpect(jsonPath("$.errors[0].field").value(campo))
                .andExpect(jsonPath("$.errors[0].message").value(mensaje));
    }

    /** Recorre un dato de entrada, con los que lleva dentro, y anota cada decimal sin {@code @Digits}. */
    private static void revisar(Type tipo, Set<String> sinTope, Set<Class<?>> vistos) {
        if (tipo instanceof ParameterizedType lista) {
            for (Type elemento : lista.getActualTypeArguments()) {
                revisar(elemento, sinTope, vistos);
            }
        } else if (tipo instanceof Class<?> clase && clase.isRecord() && vistos.add(clase)) {
            for (RecordComponent dato : clase.getRecordComponents()) {
                if (dato.getType() == BigDecimal.class && !tieneTope(clase, dato)) {
                    sinTope.add(clase.getSimpleName() + "." + dato.getName());
                }
                revisar(dato.getGenericType(), sinTope, vistos);
            }
        }
    }

    /** Las anotaciones de validación de un registro quedan en su campo. */
    private static boolean tieneTope(Class<?> clase, RecordComponent dato) {
        try {
            AnnotatedElement campo = clase.getDeclaredField(dato.getName());
            return campo.isAnnotationPresent(Digits.class);
        } catch (NoSuchFieldException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
