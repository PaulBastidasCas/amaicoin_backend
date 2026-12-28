package ec.amaicoin.avatar;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.StoreTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** RF-AVA-01 y RF-AVA-03: el personaje, su ropa y los espacios que configura el administrador. */
class AvatarTest extends StoreTest {

    @Test
    void ponerseUnFondoReemplazaElQueLleva() throws Exception {
        String noche = prendaParaTodos("BACKGROUND");
        Dispositivo ana = nuevoEstudiante();
        String id = consultaComoPropietario("SELECT id FROM products WHERE avatar_asset_key = '" + noche + "'");
        api.perform(con(ana, get("/api/student/avatar"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].slot").value("BACKGROUND")).andExpect(jsonPath("$[0].assets", contains("park_day")))
                .andExpect(jsonPath("$[?(@.slot == 'CHARACTER')].assets[0]").isNotEmpty());

        ponerse(ana, id).andExpect(status().isOk()).andExpect(jsonPath("$[0].assets", contains(noche)));
        ponerse(ana, id).andExpect(status().isOk()).andExpect(jsonPath("$[0].assets", contains(noche)));
        api.perform(con(ana, get("/api/student/avatar/wardrobe"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.productId == '" + id + "')].equipped").value(hasItem(true)))
                .andExpect(jsonPath("$[?(@.assetKey == 'park_day')].equipped").value(hasItem(false)))
                .andExpect(jsonPath("$[?(@.slot == 'CHARACTER')]").isEmpty());

        // Sin nada puesto, se dibuja el fondo por defecto.
        quitarse(ana, id).andExpect(status().isOk()).andExpect(jsonPath("$[0].assets", contains("park_day")));
        quitarse(ana, id).andExpect(status().isOk());
        ponerse(ana, UUID.randomUUID().toString()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ITEM_NOT_OWNED"));
    }

    @Test
    void cabenTresAccesoriosYElCuartoEspera() throws Exception {
        String[] ids = new String[4];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = consultaComoPropietario(
                    "SELECT id FROM products WHERE avatar_asset_key = '" + prendaParaTodos("ACCESSORY") + "'");
        }
        Dispositivo ana = nuevoEstudiante();
        for (int i = 0; i < 3; i++) {
            ponerse(ana, ids[i]).andExpect(status().isOk());
        }
        ponerse(ana, ids[3]).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP007"));
        quitarse(ana, ids[0]).andExpect(status().isOk());
        ponerse(ana, ids[3]).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.slot == 'ACCESSORY')].assets[2]").isNotEmpty());
    }

    @Test
    void elPrimerCambioDePersonajeEsGratisYElSegundoSePaga() throws Exception {
        Dispositivo ana = clienteConMonedas("1");
        String primero = consultaComoPropietario("SELECT product_id FROM user_avatar_equipped WHERE slot = 'CHARACTER'"
                + " AND user_id = '" + ana.usuario() + "'");
        String segundo = consultaComoPropietario("SELECT id FROM products WHERE avatar_slot = 'CHARACTER' AND price = 0"
                + " AND id <> '" + primero + "'");
        personajes(ana).andExpect(jsonPath("$.length()").value(2)).andExpect(jsonPath("$[0].current").value(true))
                .andExpect(jsonPath("$[0].productId").value(primero)).andExpect(jsonPath("$[1].priceTc").value(0));
        ponerse(ana, primero).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("USE_CHARACTER_CHANGE"));

        cambiar(ana, segundo, "0").andExpect(status().isOk()).andExpect(jsonPath("$.characterChanges").value(1));
        cambiar(ana, segundo, "0").andExpect(status().isOk()).andExpect(jsonPath("$.characterChanges").value(1));
        personajes(ana).andExpect(jsonPath("$[0].productId").value(segundo)).andExpect(jsonPath("$[1].priceTc").value(0.25));
        cambiar(ana, primero, "0").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP007"));
        cambiar(ana, primero, "0.25").andExpect(status().isOk()).andExpect(jsonPath("$.paidTc").value(0.25))
                .andExpect(jsonPath("$.balance").value(0.75));
    }

    @Test
    void elAdministradorConfiguraLosEspacios() throws Exception {
        Dispositivo admin = administrador();
        String codigo = "PRUEBA_" + UUID.randomUUID().toString().replaceAll("[^a-f]", "").toUpperCase() + "X";
        codigo = codigo.substring(0, Math.min(codigo.length(), 20));
        espacio(admin, null, codigo, 2, true).andExpect(status().isCreated()).andExpect(jsonPath("$.maxItems").value(2));
        espacio(admin, null, codigo, 2, true).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE"));
        espacio(admin, codigo, codigo, 1, false).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        api.perform(con(admin, get("/api/admin/avatar-slots"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code == '" + codigo + "')].maxItems").value(hasItem(1)));
        api.perform(con(nuevoEstudiante(), get("/api/student/avatar")))
                .andExpect(jsonPath("$[?(@.slot == '" + codigo + "')]").isEmpty());

        espacio(admin, "CHARACTER", "CHARACTER", 1, false).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CHARACTER_SLOT_FIXED"));
        api.perform(con(nuevoEstudiante(), get("/api/admin/avatar-slots"))).andExpect(status().isForbidden());
    }

    /** Una prenda gratuita, que la base reparte a todos los estudiantes. Devuelve el nombre de su dibujo. */
    private String prendaParaTodos(String espacio) throws Exception {
        String dibujo = "prueba_" + UUID.randomUUID().toString().substring(0, 8);
        api.perform(con(administrador(), conJson(post("/api/admin/products"), """
                {"name":"Prenda de prueba","type":"AVATAR_ITEM","price":0,"avatarSlot":"%s","avatarAssetKey":"%s"}"""
                .formatted(espacio, dibujo)))).andExpect(status().isCreated());
        return dibujo;
    }

    private ResultActions ponerse(Dispositivo quien, String prenda) throws Exception {
        return api.perform(con(quien, put("/api/student/avatar/items/{id}", prenda)));
    }

    private ResultActions quitarse(Dispositivo quien, String prenda) throws Exception {
        return api.perform(con(quien, delete("/api/student/avatar/items/{id}", prenda)));
    }

    private ResultActions personajes(Dispositivo quien) throws Exception {
        return api.perform(con(quien, get("/api/student/character"))).andExpect(status().isOk());
    }

    private ResultActions cambiar(Dispositivo quien, String personaje, String precio) throws Exception {
        return api.perform(con(quien, conJson(put("/api/student/character"),
                "{\"productId\":\"" + personaje + "\",\"priceTc\":" + precio + "}")));
    }

    /** @param ruta el código del espacio que se edita, o vacío para crear uno */
    private ResultActions espacio(Dispositivo quien, String ruta, String codigo, int caben, boolean encendido)
            throws Exception {
        String datos = """
                {"code":"%s","name":"Espacio de prueba","maxItems":%d,"sortOrder":900,"active":%s}"""
                .formatted(codigo, caben, encendido);
        return api.perform(con(quien, conJson(ruta == null ? post("/api/admin/avatar-slots")
                : put("/api/admin/avatar-slots/{codigo}", ruta), datos)));
    }
}
