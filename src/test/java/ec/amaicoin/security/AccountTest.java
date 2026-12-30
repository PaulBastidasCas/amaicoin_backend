package ec.amaicoin.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.CorreosDePrueba;
import ec.amaicoin.support.FakeGoogle;
import ec.amaicoin.support.StoreTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** RF-AUT-01.5, RF-AUT-01.6, RF-AUT-01.9 y RF-AUT-03.10: lo que cada persona cambia de su propia cuenta. */
class AccountTest extends StoreTest {

    private static final String CLAVE = "un caballo azul en Otavalo";
    private static final String OTRA = "tres llamas verdes en Ibarra";

    @Autowired
    private CorreosDePrueba correos;

    private final String email = "ana." + UUID.randomUUID() + "@example.com";

    /** RNF-PRV-03: la cédula de otra persona se podía registrar, así que la aplicación ya no la pide ni la guarda. */
    @Test
    void laCuentaNoTieneCedula() throws Exception {
        Dispositivo ana = nuevoEstudiante();
        api.perform(con(ana, get("/api/account/profile"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.googleLinked").value(true)).andExpect(jsonPath("$.cedula").doesNotHaveJsonPath());
        perfil(ana, "Anita").andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("Anita"))
                .andExpect(jsonPath("$.cedula").doesNotHaveJsonPath());
        perfil(ana, " ").andExpect(status().isOk()).andExpect(jsonPath("$.displayName").isEmpty());

        Dispositivo admin = administrador();
        api.perform(con(admin, get("/api/admin/users/{id}", ana.usuario()))).andExpect(status().isOk())
                .andExpect(jsonPath("$.cedula").doesNotHaveJsonPath());
        api.perform(con(admin, conJson(put("/api/admin/users/{id}/cedula", ana.usuario()), "{\"cedula\":null}")))
                .andExpect(status().isNotFound());
        assertThat(consultaComoPropietario("SELECT string_agg(table_name || '.' || column_name, ', ') FROM information_schema.columns"
                + " WHERE table_schema = 'public' AND column_name ~ 'cedula'")).isNull();
    }

    /** Abreviado, lo ven los demás estudiantes: vale la misma regla que al registrarse. */
    @Test
    void elNombreDelPerfilNoPuedeTraerUnEnlace() throws Exception {
        api.perform(con(nuevoEstudiante(), conJson(put("/api/account/profile"), "{\"fullName\":\"Entra a premios.example\"}")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("fullName"));
    }

    /** El alias se ve antes que el nombre, así que tampoco puede traer un enlace ni parecer de la tienda. */
    @Test
    void elAliasNoPuedeTraerUnEnlaceNiParecerDeLaTienda() throws Exception {
        Dispositivo ana = nuevoEstudiante();
        for (String alias : new String[] {"https://bit.ly/regalo", "0991234567", "Admin AmaiCoin"}) {
            perfil(ana, alias).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_ALIAS"));
        }
        perfil(ana, "Anita 2010").andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("Anita 2010"));
        api.perform(con(ana, conJson(put("/api/account/profile"), "{\"fullName\":\"Soporte AmaiCoin\"}")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_NAME"));
    }

    @Test
    void cambiarLaContrasenaCierraLosDemasDispositivos() throws Exception {
        Dispositivo telefono = cuentaConContrasena();
        Dispositivo computadora = dispositivo(entrar(CLAVE).andReturn().getResponse());
        cambiarClave(telefono, OTRA, OTRA).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("WRONG_PASSWORD"));
        cambiarClave(telefono, CLAVE, "corta").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));
        cambiarClave(telefono, CLAVE, OTRA).andExpect(status().isNoContent());

        api.perform(renovacion(computadora.cookie())).andExpect(status().isUnauthorized());
        api.perform(renovacion(telefono.cookie())).andExpect(status().isOk());
        entrar(CLAVE).andExpect(status().isUnauthorized());
        entrar(OTRA).andExpect(status().isOk());

        // Tres fallos la bloquean, igual que al ingresar.
        for (int i = 0; i < 3; i++) {
            cambiarClave(telefono, CLAVE, CLAVE).andExpect(status().isForbidden());
        }
        cambiarClave(telefono, OTRA, CLAVE).andExpect(status().isLocked()).andExpect(jsonPath("$.code").value("AP019"));
        cambiarClave(nuevoEstudiante(), CLAVE, OTRA).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NO_PASSWORD"));
    }

    @Test
    void unirGooglePideLaContrasenaReciente() throws Exception {
        Dispositivo ana = cuentaConContrasena();
        String google = FakeGoogle.idToken(UUID.randomUUID().toString(), email);
        api.perform(ingresoConGoogle(google)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GOOGLE_LINK_REQUIRED"));

        sinReglas("WITH viejos AS (UPDATE login_attempts SET created_at = created_at - interval '1 hour'"
                + " WHERE user_id = ? RETURNING id) SELECT count(*) FROM viejos", ana.usuario());
        unir(ana, google, null).andExpect(status().isPreconditionRequired()).andExpect(jsonPath("$.code").value("AP018"));
        unir(ana, google, OTRA).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("WRONG_PASSWORD"));
        unir(ana, FakeGoogle.idToken(UUID.randomUUID().toString(), "otra." + email), CLAVE)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP007"));
        unir(ana, google, CLAVE).andExpect(status().isOk()).andExpect(jsonPath("$.googleLinked").value(true));
        api.perform(ingresoConGoogle(google)).andExpect(status().isOk());
    }

    private Dispositivo cuentaConContrasena() throws Exception {
        api.perform(conJson(post("/api/auth/register"), "{\"email\":\"" + email + "\",\"fullName\":\"Ana Prueba\"}"))
                .andExpect(status().isAccepted());
        api.perform(conJson(post("/api/auth/verify-email"),
                "{\"token\":\"" + correos.token(email) + "\",\"password\":\"" + CLAVE + "\"}")).andExpect(status().isNoContent());
        return dispositivo(entrar(CLAVE).andExpect(status().isOk()).andReturn().getResponse());
    }

    private ResultActions entrar(String clave) throws Exception {
        return api.perform(conJson(post("/api/auth/login"),
                "{\"email\":\"" + email + "\",\"password\":\"" + clave + "\"}"));
    }

    private ResultActions perfil(Dispositivo quien, String alias) throws Exception {
        return api.perform(con(quien, conJson(put("/api/account/profile"),
                "{\"fullName\":\"Ana Prueba\",\"displayName\":\"" + alias + "\"}")));
    }

    private ResultActions cambiarClave(Dispositivo quien, String actual, String nueva) throws Exception {
        return api.perform(con(quien, conJson(put("/api/account/password"),
                "{\"currentPassword\":\"" + actual + "\",\"newPassword\":\"" + nueva + "\"}")));
    }

    private ResultActions unir(Dispositivo quien, String idToken, String clave) throws Exception {
        return api.perform(con(quien, conJson(put("/api/account/google"), "{\"idToken\":\"" + idToken + "\",\"password\":"
                + (clave == null ? "null" : "\"" + clave + "\"") + "}")));
    }
}
