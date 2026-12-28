package ec.amaicoin.commerce;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.ApiTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

/** RF-OPE-02: el administrador crea y edita productos, y nadie pisa el cambio de otro. */
class ProductAdminTest extends ApiTest {

    private static final String CAFE = "{\"name\":\"Café\",\"type\":\"PHYSICAL\",\"price\":%s,\"unitCost\":0.40,\"version\":%d}";

    @Test
    void crearEditarYDetectarUnaEdicionVieja() throws Exception {
        Dispositivo admin = administrador();
        String id = valor(api.perform(con(admin, conJson(post("/api/admin/products"), CAFE.formatted("1.25", 0))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.version").value(0))
                .andReturn().getResponse(), "id");
        api.perform(con(admin, conJson(put("/api/admin/products/{id}", id), CAFE.formatted("1.50", 0))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.price").value(1.5))
                .andExpect(jsonPath("$.version").value(1));
        api.perform(con(admin, conJson(put("/api/admin/products/{id}", id), CAFE.formatted("1.75", 0))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
        api.perform(con(admin, get("/api/admin/products/{id}", id))).andExpect(jsonPath("$.price").value(1.5));
        api.perform(con(admin, get("/api/admin/products/{id}", UUID.randomUUID()))).andExpect(status().isNotFound());
        api.perform(con(admin, get("/api/admin/products").param("type", "PHYSICAL").param("size", "1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].type").value("PHYSICAL"));
    }

    @Test
    void losDatosInvalidosNoSeGuardan() throws Exception {
        Dispositivo admin = administrador();
        api.perform(con(admin, conJson(post("/api/admin/products"), "{\"name\":\" \",\"type\":\"PHYSICAL\",\"price\":1}")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("name"));
        // Un paquete digital sin cantidad, o algo físico con ella: lo rechaza la base.
        for (String datos : new String[] {"\"type\":\"DIGITAL_HEART\"", "\"type\":\"CHARACTER_CHANGE\"",
                "\"type\":\"DIGITAL_HEART\",\"digitalAmount\":0", "\"type\":\"PHYSICAL\",\"digitalAmount\":1"}) {
            api.perform(con(admin, conJson(post("/api/admin/products"), "{\"name\":\"Paquete\",\"price\":1," + datos + "}")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_DATA"));
        }
    }

    @Test
    void laImagenSeSubeAparteYDevuelveSuDireccion() throws Exception {
        MockMultipartFile imagen = new MockMultipartFile("image", "agua.png", "image/png",
                new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 1});
        api.perform(multipart("/api/admin/products/images").file(imagen)
                        .header("Authorization", "Bearer " + administrador().jwt()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.url").value(startsWith("https://")));
        api.perform(multipart("/api/admin/products/images").file(imagen)
                        .header("Authorization", "Bearer " + nuevoEstudiante().jwt()))
                .andExpect(status().isForbidden());
    }

    @Test
    void unEstudianteNoAdministraElCatalogo() throws Exception {
        api.perform(con(nuevoEstudiante(), conJson(post("/api/admin/products"), CAFE.formatted("0.01", 0))))
                .andExpect(status().isForbidden());
    }
}
