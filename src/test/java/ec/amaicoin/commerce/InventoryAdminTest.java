package ec.amaicoin.commerce;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.StoreTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** RF-INV-01: el stock cambia solo con movimientos, y avisa cuando llega a su mínimo. */
class InventoryAdminTest extends StoreTest {

    @Test
    void reponerYRegistrarMermas() throws Exception {
        Tienda tienda = nuevaTienda(5);
        Dispositivo admin = administrador();
        String clave = UUID.randomUUID().toString();
        mover(admin, tienda, 10, "RESTOCK", clave).andExpect(status().isCreated()).andExpect(jsonPath("$.stock").value(15));
        mover(admin, tienda, 10, "RESTOCK", clave).andExpect(status().isCreated()).andExpect(jsonPath("$.stock").value(15));
        mover(admin, tienda, -2, "SHRINKAGE", null).andExpect(jsonPath("$.stock").value(13));
        mover(admin, tienda, -20, "SHRINKAGE", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AP008"));
        mover(admin, tienda, -1, "RESTOCK", null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AP007"));
        api.perform(con(admin, get("/api/admin/inventory/movements").param("cartId", tienda.carrito().toString())
                        .param("productId", tienda.producto().toString()))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].delta").value(-2));
        mover(nuevoVendedor(tienda.carrito()), tienda, 1, "RESTOCK", null).andExpect(status().isForbidden());
    }

    @Test
    void elMinimoAvisaSinCambiarElStock() throws Exception {
        Tienda tienda = nuevaTienda(5);
        Dispositivo admin = administrador();
        String suFila = "$[?(@.cartId == '" + tienda.carrito() + "')]";
        api.perform(con(admin, get("/api/admin/inventory/alerts"))).andExpect(status().isOk())
                .andExpect(jsonPath(suFila).isEmpty());
        api.perform(con(admin, conJson(put("/api/admin/inventory/{carrito}/{producto}/minimum", tienda.carrito(),
                tienda.producto()), "{\"minStock\":5}"))).andExpect(status().isNoContent());
        api.perform(con(admin, get("/api/admin/inventory/alerts"))).andExpect(jsonPath(suFila).isNotEmpty());
        api.perform(con(admin, get("/api/admin/inventory").param("cartId", tienda.carrito().toString())))
                .andExpect(jsonPath("$[0].stock").value(5)).andExpect(jsonPath("$[0].minStock").value(5))
                .andExpect(jsonPath("$[0].needsRestock").value(true));

        // Un producto que el carrito todavía no tenía entra sin stock.
        String nuevo = comoAdministrador(
                "INSERT INTO products (name, price, type) VALUES ('Jugo', 1, 'PHYSICAL') RETURNING id");
        api.perform(con(admin, conJson(put("/api/admin/inventory/{carrito}/{producto}/minimum", tienda.carrito(), nuevo),
                "{\"minStock\":2}"))).andExpect(status().isNoContent());
        api.perform(con(admin, get("/api/admin/inventory").param("cartId", tienda.carrito().toString())))
                .andExpect(jsonPath("$.length()").value(2)).andExpect(jsonPath("$[1].stock").value(0));
    }

    private ResultActions mover(Dispositivo quien, Tienda tienda, int cantidad, String motivo, String clave)
            throws Exception {
        return api.perform(con(quien, conJson(post("/api/admin/inventory/movements"), """
                {"cartId":"%s","productId":"%s","delta":%d,"reason":"%s","note":"Prueba","requestKey":"%s"}"""
                .formatted(tienda.carrito(), tienda.producto(), cantidad, motivo,
                        clave != null ? clave : UUID.randomUUID().toString()))));
    }
}
