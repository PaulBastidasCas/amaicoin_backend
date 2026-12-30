package ec.amaicoin.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.db.channel.DbChannel;
import ec.amaicoin.db.error.DbErrorCode;
import ec.amaicoin.support.DatabaseTest;
import ec.amaicoin.web.error.ApiExceptionHandler;
import ec.amaicoin.web.error.DbExceptionHandler;
import ec.amaicoin.web.error.UnexpectedExceptionHandler;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Un error real de la base llega a la PWA con su estado HTTP, su código y un mensaje que no revela el esquema. */
class DbExceptionHandlerTest extends DatabaseTest {

    @Autowired
    PlatformTransactionManager transacciones;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DbExceptionHandler manejador;

    @Autowired
    ApiExceptionHandler deLaApi;

    @Autowired
    UnexpectedExceptionHandler inesperados;

    MockMvc api;

    @BeforeEach
    void preparar() {
        api = MockMvcBuilders.standaloneSetup(new ControladorDePrueba(new TransactionTemplate(transacciones), jdbc))
                .setControllerAdvice(inesperados, manejador, deLaApi)
                .build();
    }

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void unActorSinPermisoRecibe403ConElMensajeDeLaBase() throws Exception {
        api.perform(get("/sin-actor"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AP010"))
                .andExpect(jsonPath("$.detail").value("Operación reservada al rol ADMIN"));
    }

    @Test
    void escribirFueraDeLaApiDeLaBaseRecibe403SinNombrarLaTabla() throws Exception {
        api.perform(get("/escritura-directa"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PERMISSION_DENIED"))
                .andExpect(jsonPath("$.detail").value(not(containsString("coin_ledger"))));
    }

    @Test
    void unDatoConMalFormatoRecibe400() throws Exception {
        api.perform(get("/dato-invalido"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_DATA"));
    }

    @Test
    void unErrorQueApareceAlConfirmarTambienSeTraduce() throws Exception {
        String admin = consultaComoPropietario("SELECT id FROM users WHERE role = 'ADMIN'");
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(admin, null, "ROLE_ADMIN"));
        api.perform(get("/error-al-confirmar"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AP016"))
                .andExpect(jsonPath("$.detail").value("Un nivel más difícil no puede pagar menos que uno más fácil"));
    }

    @Test
    void unInterbloqueoPideReintentar() throws Exception {
        api.perform(get("/interbloqueo"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("BUSY"));
    }

    /** Los demás manejadores van antes: por eso las otras pruebas, que también los tienen a los tres, no cambian. */
    @Test
    void unErrorDeProgramacionRecibe500SinSuMensajeYConUnNumeroParaBuscarlo() throws Exception {
        api.perform(get("/error-de-programacion"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.errorId").isNotEmpty())
                .andExpect(content().string(not(containsString("dato interno"))));
    }

    @Test
    void unaFilaQueCambioOtraPersonaEsUnConflicto() {
        assertThat(DbErrorCode.of(new OptimisticLockingFailureException("prueba"))).isEqualTo(DbErrorCode.VERSION_CONFLICT);
    }

    /** Si una migración estrena un código, esta prueba avisa que falta su estado HTTP. */
    @Test
    void todosLosCodigosDeLaBaseTienenSuEstadoHttp() throws IOException {
        Pattern error = Pattern.compile("ERRCODE = '(AP\\d{3})'");
        Set<String> enLaBase = new TreeSet<>();
        for (Resource migracion : new PathMatchingResourcePatternResolver().getResources("classpath:db/migration/*.sql")) {
            Matcher codigo = error.matcher(migracion.getContentAsString(StandardCharsets.UTF_8));
            while (codigo.find()) {
                enLaBase.add(codigo.group(1));
            }
        }
        Set<String> enJava = Arrays.stream(DbErrorCode.values()).filter(DbErrorCode::isBusinessRule).map(Enum::name)
                .collect(Collectors.toSet());
        assertThat(enLaBase).isNotEmpty();
        assertThat(enJava).containsExactlyInAnyOrderElementsOf(enLaBase);
    }

    /** Provoca cada error con la base real. Los servicios de verdad nunca escriben SQL aquí. */
    @RestController
    static class ControladorDePrueba {

        private final TransactionTemplate transaccion;
        private final JdbcTemplate jdbc;

        ControladorDePrueba(TransactionTemplate transaccion, JdbcTemplate jdbc) {
            this.transaccion = transaccion;
            this.jdbc = jdbc;
        }

        @GetMapping("/sin-actor")
        String sinActor() {
            return DbChannel.ADMIN.call(() -> transaccion.execute(estado -> jdbc.queryForObject(
                    "SELECT fn_admin_unlock_credentials(gen_random_uuid())::text", String.class)));
        }

        @GetMapping("/escritura-directa")
        void escrituraDirecta() {
            transaccion.executeWithoutResult(estado -> jdbc.update(
                    "INSERT INTO coin_ledger (user_id, amount, reason, idempotency_key) VALUES (gen_random_uuid(), 100, 'ADMIN_GRANT', 'x')"));
        }

        @GetMapping("/dato-invalido")
        String datoInvalido() {
            return transaccion.execute(estado -> jdbc.queryForObject("SELECT 'abc'::int::text", String.class));
        }

        @GetMapping("/error-al-confirmar")
        void errorAlConfirmar() {
            DbChannel.ADMIN.call(() -> transaccion.execute(estado -> jdbc.update(
                    "UPDATE game_levels SET reward_tc = 0.05 WHERE game_code = 'bloques' AND level = 'EASY'")));
        }

        @GetMapping("/error-de-programacion")
        void errorDeProgramacion() {
            throw new IllegalStateException("dato interno");
        }

        @GetMapping("/interbloqueo")
        void interbloqueo() throws SQLException {
            throw new SQLException("prueba", "40P01");
        }
    }
}
