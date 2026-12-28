package ec.amaicoin.economy;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.files.Sha256;
import ec.amaicoin.support.StoreTest;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/** RF-LEG-01: publicar los textos legales y pausar los juegos. */
class ComplianceTest extends StoreTest {

    @Test
    void unaVersionNuevaSeAceptaOtraVez() throws Exception {
        Dispositivo ana = clienteConMonedas("1");
        String aceptacion = "$[?(@.code == 'REGLAMENTO_MONEDAS' && @.acceptedAt != null)]";
        api.perform(con(ana, get("/api/student/consents"))).andExpect(jsonPath(aceptacion).isNotEmpty());

        byte[] texto = "Reglamento de TiendaCoin, versión nueva".getBytes(StandardCharsets.UTF_8);
        publicar(administrador(), "REGLAMENTO_MONEDAS", texto).andExpect(status().isCreated())
                .andExpect(jsonPath("$.version").isNumber());
        api.perform(con(ana, get("/api/student/consents"))).andExpect(jsonPath(aceptacion).isEmpty());
        api.perform(get("/api/public/documents")).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].sha256").value(hasItem(Sha256.of(texto))));
        api.perform(con(administrador(), get("/api/admin/documents"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].sha256").value(Sha256.of(texto)));
    }

    @Test
    void soloElAdministradorPublicaYConUnCodigoConocido() throws Exception {
        publicar(administrador(), "REGLAMENTO", new byte[] {1}).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("code"));
        publicar(administrador(), "PRIVACIDAD", new byte[0]).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMPTY_FILE"));
        publicar(nuevoEstudiante(), "PRIVACIDAD", new byte[] {1}).andExpect(status().isForbidden());
    }

    @Test
    void unaPausaNoSeAcortaYLaLevantaElAdministrador() throws Exception {
        Dispositivo ana = nuevoEstudiante();
        String fin = LocalDate.parse(consultaComoPropietario("SELECT (now() AT TIME ZONE 'UTC')::date + 30")).toString();
        api.perform(con(ana, get("/api/student/pause"))).andExpect(jsonPath("$.pausedUntil").isEmpty());
        pausar(ana, 0).andExpect(status().isBadRequest());
        pausar(ana, 366).andExpect(status().isBadRequest());
        pausar(ana, 30).andExpect(status().isOk());
        pausar(ana, 1).andExpect(status().isOk());
        api.perform(con(ana, get("/api/student/pause"))).andExpect(jsonPath("$.pausedUntil").value(startsWith(fin)));

        api.perform(con(ana, delete("/api/admin/users/{id}/pause", ana.usuario()))).andExpect(status().isForbidden());
        api.perform(con(administrador(), delete("/api/admin/users/{id}/pause", ana.usuario())))
                .andExpect(status().isNoContent());
        api.perform(con(ana, get("/api/student/pause"))).andExpect(jsonPath("$.pausedUntil").isEmpty());
    }

    private ResultActions publicar(Dispositivo quien, String codigo, byte[] archivo) throws Exception {
        String datos = "{\"code\":\"%s\",\"title\":\"Reglamento\",\"url\":\"https://example.com/reglamento.pdf\"}"
                .formatted(codigo);
        return api.perform(multipart("/api/admin/documents")
                .file(new MockMultipartFile("document", "", "application/json", datos.getBytes(StandardCharsets.UTF_8)))
                .file(new MockMultipartFile("file", "reglamento.pdf", "application/pdf", archivo))
                .header("Authorization", "Bearer " + quien.jwt()));
    }

    private ResultActions pausar(Dispositivo quien, int dias) throws Exception {
        return api.perform(con(quien, conJson(post("/api/student/pause"), "{\"days\":" + dias + "}")));
    }
}
