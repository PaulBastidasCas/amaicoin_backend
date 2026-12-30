package ec.amaicoin.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.domain.enums.AuthTokenPurpose;
import ec.amaicoin.mail.event.AuthMail;
import ec.amaicoin.support.ApiTest;
import ec.amaicoin.support.CorreosDePrueba;
import ec.amaicoin.support.FakeGoogle;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/** RF-AUT-03 y CU-31: registrarse, entrar con contraseña, bloquearse, desbloquearse y elegir otra. */
class PasswordLoginTest extends ApiTest {

    private static final String CLAVE = "un caballo azul en Otavalo";

    @Autowired
    CorreosDePrueba correos;

    @Autowired
    ApplicationEventPublisher eventos;

    @Autowired
    TransactionTemplate transaccion;

    private final String email = "ana." + UUID.randomUUID() + "@example.com";

    @Test
    void laContrasenaLaDefineQuienAbreElEnlaceDelCorreo() throws Exception {
        registrar(email).andExpect(status().isAccepted());
        entrar(email, CLAVE).andExpect(status().isUnauthorized());

        String enlace = correos.siguiente(email).params().get("link").toString();
        assertThat(enlace).startsWith("http://localhost:5173/cuenta/confirmar#token=");
        String token = enlace.substring(enlace.indexOf('=') + 1);

        // Una contraseña que no sirve no gasta el enlace.
        for (String debil : new String[] {"corta", "1234567890", "QWERTYUIOP"}) {
            enviar("/verify-email", "{\"token\":\"%s\",\"password\":\"%s\"}", token, debil)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));
        }
        enviar("/verify-email", "{\"token\":\"%s\",\"password\":\"%s\"}", token, CLAVE).andExpect(status().isNoContent());
        enviar("/verify-email", "{\"token\":\"%s\",\"password\":\"%s\"}", token, CLAVE)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AP020"));

        entrar(email.toUpperCase(), CLAVE).andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("STUDENT"));
        assertThat(consultaComoPropietario("SELECT password_hash FROM user_credentials c JOIN users u ON u.id = c.user_id"
                + " WHERE u.email = '" + email + "'")).startsWith("{argon2}$argon2id$");
    }

    @Test
    void registrarUnCorreoQueYaTieneCuentaRespondeLoMismoYNoEscribe() throws Exception {
        crearCuenta();
        registrar(email).andExpect(status().isAccepted());
        assertThat(correos.sinMas(email)).isTrue();
    }

    /** Crear una cuenta tarda más que no hacer nada: si se notara en la espera, se sabría quién tiene una. */
    @Test
    void elTiempoDeRespuestaNoDiceSiLaCuentaExiste() throws Exception {
        crearCuenta();
        for (String correo : new String[] {email, "nadie." + UUID.randomUUID() + "@example.com"}) {
            for (String[] peticion : new String[][] {
                    {"/links", "{\"email\":\"%s\",\"purpose\":\"PASSWORD_RESET\"}"},
                    {"/register", "{\"email\":\"%s\",\"fullName\":\"Ana Prueba\"}"}}) {
                long inicio = System.nanoTime();
                enviar(peticion[0], peticion[1], correo).andExpect(status().isAccepted());
                assertThat(Duration.ofNanos(System.nanoTime() - inicio)).isGreaterThanOrEqualTo(Duration.ofMillis(250));
            }
        }
    }

    /** ana+1@gmail.com y a.na@gmail.com llegan al buzón de ana@gmail.com. */
    @Test
    void unBuzonTieneUnaSolaCuenta() throws Exception {
        String base = "ana" + UUID.randomUUID().toString().replace("-", "");
        String correo = base + "@gmail.com";
        registrar(correo).andExpect(status().isAccepted());
        enviar("/verify-email", "{\"token\":\"%s\",\"password\":\"%s\"}", correos.token(correo), CLAVE)
                .andExpect(status().isNoContent());

        String variante = base.substring(0, 5) + "." + base.substring(5) + "+otra@gmail.com";
        registrar(variante).andExpect(status().isAccepted());
        assertThat(correos.sinMas(variante)).isTrue();
        assertThat(consultaComoPropietario("SELECT count(*) FROM users WHERE email_key = '" + correo + "'")).isEqualTo("1");
        entrar(variante, CLAVE).andExpect(status().isOk());
    }

    /** El plan de Brevo es uno solo: si el registro lo agota, nadie recupera su contraseña ni su PIN. */
    @Test
    void elRegistroNoAgotaLosCorreosDelDia() throws Exception {
        registrar(email).andExpect(status().isAccepted());
        cambiarTope("registration_emails_per_day", "200", "1");
        try {
            registrar("otra." + email).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP014"));
            assertThat(correos.siguiente("alertas@example.com").subject()).contains("tope de registros");
        } finally {
            cambiarTope("registration_emails_per_day", "1", "200");
        }
        registrar("otra." + email).andExpect(status().isAccepted());
    }

    /** Cualquiera pide enlaces para cualquier correo: sin un tope propio, agotaba los de todos, también los avisos. */
    @Test
    void recuperarContrasenasNoAgotaLosCorreosDelDia() throws Exception {
        crearCuenta();
        String enlace = "{\"email\":\"%s\",\"purpose\":\"PASSWORD_RESET\"}";
        enviar("/links", enlace, email).andExpect(status().isAccepted());
        assertThat(correos.token(email)).isNotBlank();
        cambiarTope("recovery_emails_per_day", "70", "1");
        try {
            for (String correo : List.of(email, "nadie." + email)) {                 // lo mismo, exista o no la cuenta
                enviar("/links", enlace, correo).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AP014"));
            }
            assertThat(correos.siguiente("alertas@example.com").subject()).contains("enlaces de recuperación");
            registrar("otra." + email).andExpect(status().isAccepted());             // registrarse tiene su propio tope
        } finally {
            cambiarTope("recovery_emails_per_day", "1", "70");
        }
    }

    @Test
    void elNombreNoPuedeTraerUnEnlace() throws Exception {
        for (String nombre : new String[] {"Entra a premios.example", "http://premios", "<b>Ana</b>"}) {
            enviar("/register", "{\"email\":\"%s\",\"fullName\":\"%s\"}", email, nombre)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("fullName"));
        }
        enviar("/register", "{\"email\":\"%s\",\"fullName\":\"%s\"}", email, "María J. D'León-Núñez")
                .andExpect(status().isAccepted());
    }

    /** El primero pudo escribirlo otra persona, o quien se registra se equivocó. */
    @Test
    void siSeRegistraDeNuevoSinConfirmarQuedaElUltimoNombre() throws Exception {
        for (String nombre : new String[] {"Nombre Ajeno", "Ana Pérez"}) {
            enviar("/register", "{\"email\":\"%s\",\"fullName\":\"%s\"}", email, nombre)
                    .andExpect(status().isAccepted());
        }
        assertThat(consultaComoPropietario("SELECT full_name FROM users WHERE email = '" + email + "'"))
                .isEqualTo("Ana Pérez");
    }

    @Test
    void alTercerFalloSeBloqueaYElEnlaceLaDesbloquea() throws Exception {
        crearCuenta();
        for (int i = 0; i < 4; i++) {
            entrar(email, "otra contraseña").andExpect(status().isUnauthorized());
        }
        entrar(email, CLAVE).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        String token = correos.token(email);
        assertThat(correos.sinMas(email)).isTrue();
        enviar("/unlock", "{\"token\":\"%s\"}", token).andExpect(status().isNoContent());
        entrar(email, CLAVE).andExpect(status().isOk());
    }

    @Test
    void laRespuestaNoDiceSiLaCuentaExiste() throws Exception {
        crearCuenta();
        String conCuenta = entrar(email, "otra contraseña").andReturn().getResponse().getContentAsString();
        String sinCuenta = entrar("nadie@example.com", "otra contraseña").andReturn().getResponse().getContentAsString();
        assertThat(sinCuenta).isEqualTo(conCuenta);
        enviar("/links", "{\"email\":\"%s\",\"purpose\":\"PASSWORD_RESET\"}", "nadie@example.com")
                .andExpect(status().isAccepted());
    }

    @Test
    void restablecerLaContrasenaCierraLasSesionesAbiertas() throws Exception {
        crearCuenta();
        Dispositivo abierto = dispositivo(entrar(email, CLAVE).andExpect(status().isOk()).andReturn().getResponse());
        enviar("/links", "{\"email\":\"%s\",\"purpose\":\"PASSWORD_RESET\"}", email).andExpect(status().isAccepted());
        enviar("/reset-password", "{\"token\":\"%s\",\"password\":\"%s\"}", correos.token(email), "otra muy larga y mía")
                .andExpect(status().isNoContent());

        api.perform(renovacion(abierto.cookie())).andExpect(status().isUnauthorized());
        entrar(email, CLAVE).andExpect(status().isUnauthorized());
        entrar(email, "otra muy larga y mía").andExpect(status().isOk());
    }

    @Test
    void unAdministradorNoTieneContrasena() throws Exception {
        enviar("/links", "{\"email\":\"%s\",\"purpose\":\"PASSWORD_RESET\"}", "admin.prueba@gmail.com")
                .andExpect(status().isAccepted());
        assertThat(correos.sinMas("admin.prueba@gmail.com")).isTrue();
        enviar("/links", "{\"email\":\"%s\",\"purpose\":\"PIN_RESET\"}", email).andExpect(status().isBadRequest());
    }

    /** RF-AUT-01.9: Google no responde por un correo de otro proveedor. */
    @Test
    void googleNoSeUneSoloAUnaCuentaDeOtroProveedor() throws Exception {
        crearCuenta();
        api.perform(ingresoConGoogle(FakeGoogle.idToken(UUID.randomUUID().toString(), email)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GOOGLE_LINK_REQUIRED"));
    }

    @Test
    void siLaTransaccionSeDeshaceNoSaleElCorreo() throws Exception {
        AuthMail correo = new AuthMail(AuthTokenPurpose.EMAIL_VERIFY, email, "Ana", "token", 30);
        transaccion.executeWithoutResult(estado -> {
            eventos.publishEvent(correo);
            estado.setRollbackOnly();
        });
        assertThat(correos.sinMas(email)).isTrue();
        transaccion.executeWithoutResult(estado -> eventos.publishEvent(correo));
        assertThat(correos.siguiente(email).html()).contains("Hola, Ana:", "#token=token", "30 minutos");
    }

    private void cambiarTope(String parametro, String visto, String nuevo) throws Exception {
        api.perform(con(administrador(), conJson(put("/api/admin/settings/{key}", parametro),
                "{\"value\":\"" + nuevo + "\",\"previousValue\":\"" + visto + "\"}"))).andExpect(status().isOk());
    }

    private void crearCuenta() throws Exception {
        registrar(email).andExpect(status().isAccepted());
        enviar("/verify-email", "{\"token\":\"%s\",\"password\":\"%s\"}", correos.token(email), CLAVE)
                .andExpect(status().isNoContent());
    }

    private ResultActions registrar(String correo) throws Exception {
        return enviar("/register", "{\"email\":\"%s\",\"fullName\":\"%s\"}", correo, "Ana Prueba");
    }

    private ResultActions entrar(String correo, String clave) throws Exception {
        return enviar("/login", "{\"email\":\"%s\",\"password\":\"%s\"}", correo, clave);
    }

    private ResultActions enviar(String ruta, String json, Object... datos) throws Exception {
        return api.perform(post("/api/auth" + ruta).contentType(MediaType.APPLICATION_JSON).content(json.formatted(datos)));
    }
}
