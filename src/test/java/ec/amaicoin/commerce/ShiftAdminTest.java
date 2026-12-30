package ec.amaicoin.commerce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.StoreTest;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** RF-OPE-01 y RF-TUR-01.5: el administrador organiza dónde y cuándo se atiende. */
class ShiftAdminTest extends StoreTest {

    private Dispositivo admin;

    @BeforeEach
    void preparar() throws Exception {
        admin = administrador();
    }

    @Test
    void crearUnaEscuelaUnCarritoYSuFranja() throws Exception {
        String escuela = valor(crear("locations", "{\"name\":\"Escuela Sucre\",\"address\":\"Ibarra\",\"active\":true}")
                .andExpect(status().isCreated()).andReturn().getResponse(), "id");
        String carrito = valor(crear("carts", "{\"name\":\"Carrito 1\",\"active\":true}")
                .andExpect(status().isCreated()).andReturn().getResponse(), "id");
        String franja = valor(crear("schedules", franja(carrito, escuela, "08:00", "10:00"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.active").value(true)).andReturn().getResponse(), "id");
        crear("schedules", franja(carrito, escuela, "09:00", "11:00")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Ese carrito ya tiene otra franja a esa hora"));
        crear("schedules", franja(carrito, escuela, "11:00", "11:00")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_TIMES"));

        api.perform(con(admin, conJson(put("/api/admin/schedules/{id}", franja), franja(carrito, escuela, "08:30", "10:30"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.startTime").value(startsWith("08:30")));
        api.perform(con(admin, conJson(put("/api/admin/schedules/{id}", franja),
                        franja(carrito, nuevaTienda(1).escuela().toString(), "08:30", "10:30"))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SCHEDULE_PLACE_IMMUTABLE"));
        api.perform(con(admin, get("/api/admin/schedules").param("locationId", escuela)))
                .andExpect(jsonPath("$.length()").value(1));
        api.perform(con(nuevoEstudiante(), conJson(post("/api/admin/carts"), "{\"name\":\"X\",\"active\":true}")))
                .andExpect(status().isForbidden());

        api.perform(con(admin, conJson(put("/api/admin/locations/{id}", escuela), "{\"name\":\"Escuela Sucre\",\"active\":false}")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        assertThat(api.perform(get("/api/public/locations")).andReturn().getResponse().getContentAsString())
                .doesNotContain(escuela);
    }

    /** RNF-FIA-06: con la versión que leyó, nadie pisa el cambio de otro. Sin ella, gana el último. */
    @Test
    void dosAdministradoresNoSePisan() throws Exception {
        String escuela = valor(crear("locations", "{\"name\":\"Escuela Uno\",\"active\":true}")
                .andExpect(jsonPath("$.version").value(0)).andReturn().getResponse(), "id");
        String carrito = valor(crear("carts", "{\"name\":\"Carrito Uno\",\"active\":true}")
                .andExpect(jsonPath("$.version").value(0)).andReturn().getResponse(), "id");
        String franja = valor(crear("schedules", franja(carrito, escuela, "08:00", "10:00"))
                .andExpect(jsonPath("$.version").value(0)).andReturn().getResponse(), "id");
        editarDosVeces("locations/" + escuela, "{\"name\":\"Escuela %s\",\"active\":true,\"version\":0}");
        editarDosVeces("carts/" + carrito, "{\"name\":\"Carrito %s\",\"active\":true,\"version\":0}");
        editarDosVeces("schedules/" + franja, franja(carrito, escuela, "08:00", "10:00")
                .replace("Recreo", "Entrada %s").replace("\"active\":true", "\"active\":true,\"version\":0"));
        api.perform(con(admin, conJson(put("/api/admin/carts/{id}", carrito), "{\"name\":\"Carrito Tres\",\"active\":true}")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2));
    }

    @Test
    void unDiaSinAtencionAnulaLoPedidoEnEfectivoSinFalta() throws Exception {
        Tienda tienda = nuevaTienda(5);
        Dispositivo ana = clienteNuevo();
        String pedido = pedirEnEfectivo(ana, tienda, 1);
        String feriado = "{\"serviceDay\":\"%s\",\"locationId\":\"%s\",\"reason\":\"Feriado\"}"
                .formatted(tienda.dia(), tienda.escuela());
        String dia = valor(crear("days-off", feriado).andExpect(status().isCreated()).andReturn().getResponse(), "id");
        crear("days-off", feriado).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Ese día ya está marcado sin atención"));
        crear("days-off", feriado.replace(tienda.dia().toString(), "2020-01-01")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AP007"));
        api.perform(con(ana, get("/api/student/orders/{id}", pedido)))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("NO_SERVICE"));
        assertThat(turnos(tienda)).doesNotContain(tienda.dia().toString());

        api.perform(con(admin, get("/api/admin/days-off").param("size", "100")))
                .andExpect(jsonPath("$.items[*].id").value(hasItem(dia)));
        api.perform(con(admin, delete("/api/admin/days-off/{id}", dia))).andExpect(status().isNoContent());
        assertThat(turnos(tienda)).contains(tienda.dia().toString());
    }

    @Test
    void soloUnVendedorSeAsignaAUnCarrito() throws Exception {
        Tienda tienda = nuevaTienda(1);
        asignar(tienda, nuevoEstudiante().usuario()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AP007"));
        UUID vendedor = nuevoVendedor(nuevaTienda(1).carrito()).usuario();
        asignar(tienda, vendedor).andExpect(status().isNoContent());
        asignar(tienda, vendedor).andExpect(status().isNoContent());
        api.perform(con(admin, get("/api/admin/carts/{id}/staff", tienda.carrito()))).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].userId").value(vendedor.toString()));
        api.perform(con(admin, delete("/api/admin/carts/{id}/staff/{usuario}", tienda.carrito(), vendedor)))
                .andExpect(status().isNoContent());
        api.perform(con(admin, get("/api/admin/carts/{id}/staff", tienda.carrito())))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void loPagadoYNoRetiradoSeVeYSeAmplia() throws Exception {
        Tienda tienda = nuevaTienda(5);
        String pedido = pedirComoInvitado(tienda);
        ampliar(pedido, tienda.dia().plusWeeks(2)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AP001"));
        api.perform(con(admin, conJson(post("/api/admin/payments/{id}/validate", pedido),
                "{\"reference\":\"TX" + UUID.randomUUID().toString().substring(0, 13) + "\",\"confirmed\":true}")))
                .andExpect(status().isNoContent());
        envejecer(pedido, "pickup_until = now() - interval '2 days'");
        api.perform(con(admin, get("/api/admin/unclaimed-orders").param("size", "100"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].orderId").value(hasItem(pedido)));

        ampliar(pedido, tienda.dia().plusWeeks(2)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VERIFIED"));
        ampliar(pedido, tienda.dia().plusWeeks(1)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AP007"));
    }

    private ResultActions crear(String recurso, String datos) throws Exception {
        return api.perform(con(admin, conJson(post("/api/admin/" + recurso), datos)));
    }

    /** Los dos leyeron la versión 0: el segundo debe volver a cargar. */
    private void editarDosVeces(String recurso, String datos) throws Exception {
        api.perform(con(admin, conJson(put("/api/admin/" + recurso), datos.formatted("Dos"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        api.perform(con(admin, conJson(put("/api/admin/" + recurso), datos.formatted("Tres"))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
    }

    private ResultActions asignar(Tienda tienda, UUID usuario) throws Exception {
        return api.perform(con(admin, put("/api/admin/carts/{id}/staff/{usuario}", tienda.carrito(), usuario)));
    }

    private ResultActions ampliar(String pedido, LocalDate dia) throws Exception {
        return api.perform(con(admin, conJson(post("/api/admin/unclaimed-orders/{id}/extend", pedido),
                "{\"day\":\"%s\",\"note\":\"Viene otro día\"}".formatted(dia))));
    }

    private String turnos(Tienda tienda) throws Exception {
        return api.perform(get("/api/public/locations/{id}/turns", tienda.escuela())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private static String franja(String carrito, String escuela, String inicio, String fin) {
        return """
                {"cartId":"%s","locationId":"%s","slotName":"Recreo","dayOfWeek":1,"startTime":"%s","endTime":"%s",
                 "active":true}""".formatted(carrito, escuela, inicio, fin);
    }
}
