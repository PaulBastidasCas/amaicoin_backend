package ec.amaicoin.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.ApiTest;
import ec.amaicoin.support.FakeGoogle;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** RF-AUT-01 y CP-143: solo un ID token de Google para nuestra PWA abre una sesión. */
class GoogleLoginTest extends ApiTest {

    private final String sub = UUID.randomUUID().toString();
    private final String email = sub + "@gmail.com";

    @Test
    void elPrimerIngresoCreaUnEstudianteYAbreSuSesion() throws Exception {
        api.perform(ingresoConGoogle(FakeGoogle.idToken(sub, email)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.expiresInSeconds").value(900))
                .andExpect(jsonPath("$.user.role").value("STUDENT"))
                .andExpect(jsonPath("$.user.fullName").value("Ana Prueba"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Set-Cookie", allOf(containsString(COOKIE + "="), containsString("Path=/api/auth"),
                        containsString("Secure"), containsString("HttpOnly"), containsString("SameSite=Strict"))));
    }

    /** Nadie revisa el nombre de una cuenta de Google, y abreviado sale en los rankings. */
    @Test
    void elNombreDeGoogleEntraSinEnlaces() throws Exception {
        api.perform(ingresoConGoogle(FakeGoogle.idToken(sub, email, datos -> datos.claim("name", "bit.ly/regalo Entra"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.fullName").value("bit. ly regalo Entra"));
        String otro = UUID.randomUUID().toString();
        api.perform(ingresoConGoogle(FakeGoogle.idToken(otro, otro + "@gmail.com", datos -> datos.claim("name", "123"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.fullName").value("Usuario"));
    }

    @Test
    void volverAIngresarReconoceLaMismaCuenta() throws Exception {
        assertThat(ingresar(sub, email).usuario()).isEqualTo(ingresar(sub, email).usuario());
    }

    @Test
    void unIdTokenQueNoEsValidoNoAbreSesion() throws Exception {
        List<String> rechazados = List.of(
                FakeGoogle.idTokenFalsificado(sub, email),
                FakeGoogle.idToken(sub, email, datos -> datos.audience(List.of("otra-aplicacion"))),
                FakeGoogle.idToken(sub, email, datos -> datos.issuer("https://otro.example")),
                FakeGoogle.idToken(sub, email, datos -> datos.issuedAt(Instant.now().minusSeconds(7200))
                        .expiresAt(Instant.now().minusSeconds(3600))),
                "esto-no-es-un-token");
        for (String idToken : rechazados) {
            api.perform(ingresoConGoogle(idToken))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_GOOGLE_TOKEN"))
                    .andExpect(header().doesNotExist("Set-Cookie"));
        }
        assertThat(consultaComoPropietario("SELECT count(*) FROM users WHERE email = '" + email + "'")).isEqualTo("0");
    }

    @Test
    void sinIdTokenRespondeQueDatoFalta() throws Exception {
        api.perform(post("/api/auth/google").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.errors[0].field").value("idToken"));
    }

    @Test
    void elIntentoRechazadoQuedaRegistrado() throws Exception {
        api.perform(ingresoConGoogle(FakeGoogle.idToken(sub, email, datos -> datos.claim("email_verified", false))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("GOOGLE_EMAIL_UNVERIFIED"));
        assertThat(consultaComoPropietario("SELECT count(*) FROM login_attempts WHERE failure_reason = 'UNVERIFIED'"
                + " AND email_hash = fn_sha256_hex('" + email + "')")).isEqualTo("1");
    }

    @Test
    void unaCuentaDesactivadaNoEntra() throws Exception {
        Dispositivo estudiante = nuevoEstudiante();
        String correo = consultaComoPropietario("UPDATE users SET is_active = false WHERE id = '" + estudiante.usuario()
                + "' RETURNING email");
        api.perform(ingresoConGoogle(FakeGoogle.idToken(correo.replace("@gmail.com", ""), correo)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_INACTIVE"));
        api.perform(renovacion(estudiante.cookie())).andExpect(status().isUnauthorized());
    }

    /** El rol ADMIN solo vale por el canal de administración: si la petición fuera por el otro, no vería su sesión. */
    @Test
    void elAdministradorEntraConGoogle() throws Exception {
        Dispositivo admin = administrador();
        api.perform(con(admin, get("/api/account/sessions")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].current").isBoolean());
        assertThat(consultaComoPropietario("SELECT role FROM users WHERE id = '" + admin.usuario() + "'")).isEqualTo("ADMIN");
    }
}
