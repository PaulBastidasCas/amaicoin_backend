package ec.amaicoin.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.ApiTest;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** La descripción de la API que usa la PWA para generar sus tipos: trae todas las rutas, sin sesión y solo en desarrollo. */
@SpringBootTest(properties = {"springdoc.api-docs.enabled=true", "springdoc.swagger-ui.enabled=true"})
class OpenApiTest extends ApiTest {

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping rutas;

    @Autowired
    private JsonMapper json;

    @Test
    void describeTodasLasRutasConSuError() throws Exception {
        JsonNode api = json.readTree(this.api.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray());
        Set<String> reales = new TreeSet<>();
        rutas.getHandlerMethods().keySet().stream().flatMap(ruta -> ruta.getPatternValues().stream())
                .filter(ruta -> ruta.startsWith("/api/")).forEach(reales::add);
        assertThat(api.path("paths").propertyNames()).containsExactlyInAnyOrderElementsOf(reales);

        JsonNode pedir = api.at("/paths/~1api~1student~1orders/post");
        assertThat(pedir.path("responses").has("default")).isTrue();
        assertThat(pedir.has("security")).isFalse();                   // hereda la general: el JWT
        JsonNode publica = api.at("/paths/~1api~1public~1locations/get/security");
        assertThat(publica.isArray() && publica.isEmpty()).isTrue();
        assertThat(api.at("/components/schemas/Problem/properties/code/type").asString()).isEqualTo("string");
        this.api.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }
}
