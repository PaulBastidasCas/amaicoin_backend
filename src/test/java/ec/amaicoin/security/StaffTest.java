package ec.amaicoin.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.mail.MailMessage;
import ec.amaicoin.support.CorreosDePrueba;
import ec.amaicoin.support.FakeGoogle;
import ec.amaicoin.support.StoreTest;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** RF-AUT-02: crear al personal, cambiar roles, desactivar y desbloquear cuentas, y ver quién hizo cada cambio. */
class StaffTest extends StoreTest {

    @Autowired
    private CorreosDePrueba correos;

    private final String unico = UUID.randomUUID().toString();
    private final String email = "vende." + unico + "@gmail.com";
    private Dispositivo admin;

    @BeforeEach
    void preparar() throws Exception {
        admin = administrador();
    }

    @Test
    void unVendedorNuevoEntraYAtiendeSuCarrito() throws Exception {
        String id = valor(crear(email.toUpperCase(), "VENDOR").andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("VENDOR")).andExpect(jsonPath("$.email").value(email))
                .andReturn().getResponse(), "id");
        assertThat(correos.token(email)).isNotBlank();
        crear(email, "VENDOR").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE"))
                .andExpect(jsonPath("$.detail").value(containsString("cámbiale el rol")));
        crear("otra." + email, "STUDENT").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("STAFF_ONLY"));
        api.perform(con(admin, conJson(post("/api/admin/staff"),
                        "{\"email\":\"otra." + email + "\",\"fullName\":\"premios.example\",\"role\":\"VENDOR\"}")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("fullName"));

        api.perform(con(admin, put("/api/admin/carts/{carrito}/staff/{id}", nuevaTienda(1).carrito(), id)))
                .andExpect(status().is2xxSuccessful());
        api.perform(con(admin, get("/api/admin/staff"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + id + "')].carts[0]").value(hasItem("Carrito de prueba")));
        api.perform(con(ingresar(unico, email), get("/api/vendor/cash-sessions/turns"))).andExpect(status().isOk());
        api.perform(con(nuevoEstudiante(), get("/api/admin/staff"))).andExpect(status().isForbidden());
    }

    @Test
    void cambiarElRolODesactivarCierraSusSesiones() throws Exception {
        Dispositivo ana = ingresar(unico, email);
        cambiar(ana.usuario(), "role", "{\"role\":\"VENDOR\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("VENDOR"));
        api.perform(renovacion(ana.cookie())).andExpect(status().isUnauthorized());

        cambiar(ana.usuario(), "active", "{\"active\":false}").andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        api.perform(ingresoConGoogle(FakeGoogle.idToken(unico, email))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_INACTIVE"));
        cambiar(ana.usuario(), "active", "{\"active\":true}").andExpect(status().isOk());
        ingresar(unico, email);
        cambiar(admin.usuario(), "active", "{\"active\":false}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OWN_ACCOUNT"));
        cambiar(UUID.randomUUID(), "role", "{\"role\":\"VENDOR\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AP007"));

        api.perform(con(admin, get("/api/admin/audit").param("subject", ana.usuario().toString()).param("table", "users")
                        .param("size", "100"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.changes.role)].changes.role[1]").value(hasItem("VENDOR")))
                .andExpect(jsonPath("$.items[?(@.changes.role)].actorId").value(hasItem(admin.usuario().toString())))
                .andExpect(jsonPath("$.items[0].subjectName").isNotEmpty());
        api.perform(con(admin, get("/api/admin/audit").param("to", "2020-01-01"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
    }

    /** RF-AUT-02.13: con un panel que quedó abierto, nadie suma a otro administrador, le cambia el rol ni regala monedas. */
    @Test
    void darPermisosPideIngresarOtraVezYDeUnAdministradorNuevoSeAvisa() throws Exception {
        UUID ana = ingresar(unico, email).usuario();
        String monedas = "{\"userId\":\"%s\",\"amount\":5,\"note\":\"Prueba\",\"reason\":\"ADMIN_GRANT\",\"requestKey\":\"%s\"}"
                .formatted(ana, UUID.randomUUID());
        sinReglas("WITH viejos AS (UPDATE login_attempts SET created_at = created_at - interval '1 hour'"
                + " WHERE user_id = ? RETURNING id) SELECT count(*) FROM viejos", admin.usuario());
        crear("jefe." + email, "ADMIN").andExpect(status().isPreconditionRequired()).andExpect(jsonPath("$.code").value("AP018"));
        cambiar(ana, "role", "{\"role\":\"ADMIN\"}").andExpect(status().isPreconditionRequired());
        api.perform(con(admin, conJson(post("/api/admin/coin-adjustments"), monedas))).andExpect(status().isPreconditionRequired());
        cambiar(ana, "active", "{\"active\":false}").andExpect(status().isOk());       // cerrarle el paso a alguien no espera
        cambiar(ana, "active", "{\"active\":true}").andExpect(status().isOk());
        assertThat(correos.sinMas("admin.prueba@gmail.com")).isTrue();

        admin = administrador();
        cambiar(ana, "role", "{\"role\":\"ADMIN\"}").andExpect(status().isOk());
        MailMessage aviso = correos.siguiente("admin.prueba@gmail.com");
        assertThat(aviso.tag()).isEqualTo("new-admin");
        assertThat(aviso.html()).contains(email);
        cambiar(ana, "role", "{\"role\":\"STUDENT\"}").andExpect(status().isOk());    // las demás pruebas cuentan con uno solo
        assertThat(correos.sinMas("admin.prueba@gmail.com")).isTrue();
    }

    /** RF-AUT-05.8: entrar con Google no basta si la sesión de Google quedó abierta en ese navegador. El PIN hay que saberlo. */
    @Test
    void darPermisosPideElPinYElDeOtroAdministradorSePuedeQuitar() throws Exception {
        UUID ana = ingresar(unico, email).usuario();
        admin = administradorSinConfirmar();
        cambiar(ana, "role", "{\"role\":\"ADMIN\"}").andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("AP018")).andExpect(jsonPath("$.detail").value(containsString("PIN")));
        confirmarPin(admin, PIN_DEL_ADMIN).andExpect(status().isOk());
        cambiar(ana, "role", "{\"role\":\"ADMIN\"}").andExpect(status().isOk());
        assertThat(correos.siguiente("admin.prueba@gmail.com").tag()).isEqualTo("new-admin");
        try {
            Dispositivo otra = ingresar(unico, email);
            definirPin(otra, "7391").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("WEAK_PIN"));
            definirPin(otra, "739182").andExpect(status().isNoContent());
            api.perform(con(admin, delete("/api/admin/users/{id}/pin", ana))).andExpect(status().isNoContent());
            confirmarPin(otra, "739182").andExpect(status().isPreconditionRequired());
            api.perform(con(admin, delete("/api/admin/users/{id}/pin", admin.usuario()))).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("AP010"));
        } finally {
            cambiar(ana, "role", "{\"role\":\"STUDENT\"}").andExpect(status().isOk());   // las demás pruebas cuentan con uno
        }
        api.perform(con(admin, delete("/api/admin/users/{id}/pin", ana))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AP007"));
    }

    /** También si nace siendo administrador. A él no le llega nada, porque entra solo con Google. */
    @Test
    void deUnAdministradorCreadoEnElPanelTambienSeAvisa() throws Exception {
        String jefe = "jefe." + email;
        String id = valor(crear(jefe, "ADMIN").andExpect(status().isCreated()).andExpect(jsonPath("$.role").value("ADMIN"))
                .andReturn().getResponse(), "id");
        // Las demás pruebas cuentan con uno solo.
        cambiar(UUID.fromString(id), "role", "{\"role\":\"STUDENT\"}").andExpect(status().isOk());

        MailMessage aviso = correos.siguiente("admin.prueba@gmail.com");
        assertThat(aviso.tag()).isEqualTo("new-admin");
        assertThat(aviso.html()).contains(jefe);
        assertThat(correos.sinMas("admin.prueba@gmail.com")).isTrue();
        assertThat(correos.sinMas(jefe)).isTrue();
    }

    @Test
    void buscarUnaCuentaPorSuCorreoYPorSuEstado() throws Exception {
        String id = ingresar(unico, email).usuario().toString();
        buscar("{\"text\":\"" + unico.toUpperCase() + "\",\"role\":\"STUDENT\"}")
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].id").value(id));
        buscar("{\"text\":\"" + unico + "\",\"role\":\"VENDOR\"}").andExpect(jsonPath("$.items").isEmpty());
        buscar("{\"text\":\"" + unico.replace('-', '_') + "\"}").andExpect(jsonPath("$.items").isEmpty());

        sinReglas("UPDATE users SET is_blocked = TRUE, blocked_at = now(), blocked_reason = 'Prueba' WHERE id = ?::uuid"
                + " RETURNING id", id);
        buscar("{\"text\":\"" + unico + "\",\"blocked\":true}").andExpect(jsonPath("$.items[0].blocked").value(true));
        api.perform(con(admin, get("/api/admin/users/{id}", id))).andExpect(jsonPath("$.blockedReason").value("Prueba"));
        api.perform(con(admin, post("/api/admin/users/{id}/unblock", id))).andExpect(status().isOk())
                .andExpect(jsonPath("$.blocked").value(false));
    }

    /** RF-AUT-01.10: el alias lo ven los demás estudiantes, así que alguien debe poder quitarlo. */
    @Test
    void elAdministradorQuitaUnAliasOfensivo() throws Exception {
        Dispositivo ana = ingresar(unico, email);
        api.perform(con(ana, conJson(put("/api/account/profile"), "{\"fullName\":\"Ana Prueba\",\"displayName\":\"Feo\"}")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("Feo"));
        api.perform(con(ana, delete("/api/admin/users/{id}/display-name", ana.usuario()))).andExpect(status().isForbidden());
        api.perform(con(admin, delete("/api/admin/users/{id}/display-name", ana.usuario()))).andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").isEmpty()).andExpect(jsonPath("$.fullName").value("Ana Prueba"));
        // Sin alias sale el nombre abreviado, así que también se puede corregir.
        cambiar(ana.usuario(), "full-name", "{\"fullName\":\"Entra a premios.example\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("fullName"));
        cambiar(ana.usuario(), "full-name", "{\"fullName\":\" Ana Corregida \"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Ana Corregida"));
        api.perform(con(admin, get("/api/admin/audit").param("subject", ana.usuario().toString()).param("table", "users")))
                .andExpect(jsonPath("$.items[0].actorId").value(admin.usuario().toString()));
    }

    @Test
    void elPanelMuestraElPinBloqueadoYSePuedeDesbloquear() throws Exception {
        Dispositivo ana = ingresar(unico, email);
        api.perform(con(ana, conJson(put("/api/account/pin"), "{\"pin\":\"4826\"}"))).andExpect(status().isNoContent());
        for (int i = 0; i < 3; i++) {
            confirmarPin(ana, "1357");
        }
        confirmarPin(ana, "4826").andExpect(status().isLocked());
        api.perform(con(admin, get("/api/admin/security").param("size", "100"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.userId == '" + ana.usuario() + "')].pinLocked").value(hasItem(true)));
        api.perform(con(admin, post("/api/admin/users/{id}/unlock-credentials", ana.usuario())))
                .andExpect(status().isNoContent());
        confirmarPin(ana, "4826").andExpect(status().isOk());
        api.perform(con(admin, get("/api/admin/audit").param("subject", ana.usuario().toString())
                        .param("category", "SECURITY"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].action").value("CREDENTIALS_UNLOCKED"))
                .andExpect(jsonPath("$.items[0].detail.via").value("ADMIN"));
        api.perform(con(ana, get("/api/admin/security"))).andExpect(status().isForbidden());
    }

    private ResultActions crear(String correo, String rol) throws Exception {
        return api.perform(con(admin, conJson(post("/api/admin/staff"),
                "{\"email\":\"" + correo + "\",\"fullName\":\"Vende Prueba\",\"role\":\"" + rol + "\"}")));
    }

    private ResultActions cambiar(UUID quien, String que, String datos) throws Exception {
        return api.perform(con(admin, conJson(put("/api/admin/users/{id}/" + que, quien), datos)));
    }

    private ResultActions buscar(String filtro) throws Exception {
        return api.perform(con(admin, conJson(post("/api/admin/users/search"), filtro))).andExpect(status().isOk());
    }
}
