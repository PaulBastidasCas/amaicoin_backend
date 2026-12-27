package ec.amaicoin.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.ApiTest;
import jakarta.servlet.http.Cookie;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

/** RF-AUT-04, CP-36 y CP-150: renovar, detectar un token copiado, limitar los dispositivos y cerrar. */
class SessionTest extends ApiTest {

    @Test
    void renovarEntregaOtroJwtYOtroRefreshToken() throws Exception {
        Dispositivo antes = nuevoEstudiante();
        Dispositivo despues = renovar(antes.cookie());
        assertThat(despues.usuario()).isEqualTo(antes.usuario());
        assertThat(despues.cookie().getValue()).isNotEqualTo(antes.cookie().getValue());
        assertThat(abiertas(antes.usuario())).isEqualTo(1);
        api.perform(con(despues, get("/api/account/sessions"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].current").value(true));
    }

    @Test
    void sinLaCabeceraDeLaPwaNoSeRenuevaNiSeCierra() throws Exception {
        Dispositivo estudiante = nuevoEstudiante();
        for (String ruta : List.of("/api/auth/refresh", "/api/auth/logout")) {
            api.perform(post(ruta).cookie(estudiante.cookie()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("MISSING_CLIENT_HEADER"));
        }
        assertThat(abiertas(estudiante.usuario())).isEqualTo(1);
    }

    @Test
    void siLaRespuestaSePierdeElTokenViejoRenuevaOtraVez() throws Exception {
        Dispositivo primero = nuevoEstudiante();
        Dispositivo perdido = renovar(primero.cookie());
        Dispositivo repetido = renovar(primero.cookie());
        assertThat(repetido.cookie().getValue()).isNotEqualTo(perdido.cookie().getValue());
        assertThat(abiertas(primero.usuario())).isEqualTo(1);
    }

    @Test
    void variasRenovacionesALaVezDejanUnaSolaSesion() throws Exception {
        Dispositivo estudiante = nuevoEstudiante();
        try (ExecutorService pestanas = Executors.newFixedThreadPool(4)) {
            List<Future<Integer>> respuestas = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                respuestas.add(pestanas.submit(() ->
                        api.perform(renovacion(estudiante.cookie())).andReturn().getResponse().getStatus()));
            }
            for (Future<Integer> respuesta : respuestas) {
                assertThat(respuesta.get()).isEqualTo(200);
            }
        }
        assertThat(abiertas(estudiante.usuario())).isEqualTo(1);
    }

    @Test
    void unTokenViejoFueraDelMargenCierraLaSesionYQuedaEnLaBitacora() throws Exception {
        Dispositivo copiado = nuevoEstudiante();
        Dispositivo vigente = renovar(copiado.cookie());
        envejecerRotacion(copiado.usuario());

        api.perform(renovacion(copiado.cookie()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"))
                .andExpect(header().string("Set-Cookie", containsString("Max-Age=0")));
        api.perform(renovacion(vigente.cookie())).andExpect(status().isUnauthorized());
        assertThat(abiertas(copiado.usuario())).isZero();
        assertThat(consultaComoPropietario("SELECT count(*) FROM audit_log WHERE action = 'REFRESH_TOKEN_REUSE'"
                + " AND subject_user_id = '" + copiado.usuario() + "'")).isEqualTo("1");
    }

    @Test
    void laSextaSesionCierraLaMasAntigua() throws Exception {
        String sub = UUID.randomUUID().toString();
        List<Dispositivo> dispositivos = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            dispositivos.add(ingresar(sub, sub + "@gmail.com"));
        }
        assertThat(abiertas(dispositivos.getFirst().usuario())).isEqualTo(5);
        api.perform(renovacion(dispositivos.getFirst().cookie())).andExpect(status().isUnauthorized());
        api.perform(renovacion(dispositivos.get(1).cookie())).andExpect(status().isOk());
    }

    @Test
    void cerrarSesionBorraLaCookieYSePuedeRepetir() throws Exception {
        Dispositivo estudiante = nuevoEstudiante();
        for (int i = 0; i < 2; i++) {
            api.perform(post("/api/auth/logout").cookie(estudiante.cookie()).header(CABECERA, "pwa"))
                    .andExpect(status().isNoContent())
                    .andExpect(header().string("Set-Cookie", containsString("Max-Age=0")));
        }
        api.perform(renovacion(estudiante.cookie())).andExpect(status().isUnauthorized());
    }

    @Test
    void cerrarTodasIncluyeLosDemasDispositivos() throws Exception {
        String sub = UUID.randomUUID().toString();
        ingresar(sub, sub + "@gmail.com");
        Dispositivo segundo = ingresar(sub, sub + "@gmail.com");
        api.perform(con(segundo, delete("/api/account/sessions"))).andExpect(status().isNoContent());
        assertThat(abiertas(segundo.usuario())).isZero();
    }

    @Test
    void unaCookieInventadaNoSirve() throws Exception {
        api.perform(renovacion(new Cookie(COOKIE, "inventada"))).andExpect(status().isUnauthorized());
        api.perform(post("/api/auth/refresh").header(CABECERA, "pwa")).andExpect(status().isUnauthorized());
    }

    private Dispositivo renovar(Cookie cookie) throws Exception {
        return dispositivo(api.perform(renovacion(cookie)).andExpect(status().isOk()).andReturn().getResponse());
    }

    private static int abiertas(UUID usuario) throws SQLException {
        return Integer.parseInt(consultaComoPropietario("SELECT count(*) FROM user_sessions WHERE user_id = '" + usuario
                + "' AND rotated_at IS NULL AND revoked_at IS NULL"));
    }

    /** Simula que pasaron dos minutos. El modo réplica apaga los triggers solo en esta conexión. */
    private static void envejecerRotacion(UUID usuario) throws SQLException {
        try (Connection conexion = DriverManager.getConnection(
                    POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                Statement sentencia = conexion.createStatement()) {
            sentencia.execute("SET session_replication_role = replica");
            sentencia.executeUpdate("UPDATE user_sessions SET rotated_at = rotated_at - interval '2 minutes'"
                    + " WHERE user_id = '" + usuario + "' AND rotated_at IS NOT NULL");
        }
    }
}
