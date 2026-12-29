package ec.amaicoin.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.amaicoin.config.JwtConfig;
import ec.amaicoin.db.channel.DbChannel;
import ec.amaicoin.support.DatabaseTest;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Cada transacción va por su canal y declara a su actor, y nada de eso pasa a la siguiente. */
class ChannelAndActorTest extends DatabaseTest {

    @Autowired
    PlatformTransactionManager transacciones;

    @Autowired
    JdbcTemplate jdbc;

    TransactionTemplate transaccion;

    @BeforeEach
    void preparar() {
        transaccion = new TransactionTemplate(transacciones);
    }

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void siNadieEligeSeUsaElCanalComun() {
        assertThat(texto("SELECT session_user")).isEqualTo("amaicoin_backend");
    }

    @Test
    void elCanalDeAdministracionUsaSuUsuarioYLuegoVuelveElComun() {
        assertThat(DbChannel.ADMIN.call(() -> texto("SELECT session_user"))).isEqualTo("amaicoin_backend_admin");
        assertThat(texto("SELECT session_user")).isEqualTo("amaicoin_backend");
    }

    @Test
    void elCanalVuelveAunqueLaAccionFalle() {
        assertThatThrownBy(() -> DbChannel.ADMIN.call(() -> {
            throw new IllegalArgumentException("falla a propósito");
        })).isInstanceOf(IllegalArgumentException.class);
        assertThat(DbChannel.current()).isEqualTo(DbChannel.COMMON);
    }

    @Test
    void noSeCambiaDeCanalConUnaTransaccionAbierta() {
        assertThatThrownBy(() -> transaccion.executeWithoutResult(estado -> DbChannel.ADMIN.open()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Ya hay una transacción abierta");
    }

    @Test
    void laTransaccionDeclaraAlUsuarioDeLaSesion() {
        UUID usuario = UUID.randomUUID();
        ingresarComo(usuario.toString());
        assertThat(texto("SELECT fn_app_user_id()::text")).isEqualTo(usuario.toString());
    }

    /** RF-AUT-05.7: también desde cuál de sus sesiones, porque lo que se confirma en una no vale en otra. */
    @Test
    void laTransaccionDeclaraDeQueSesionEs() {
        String familia = UUID.randomUUID().toString();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(Jwt.withTokenValue("x")
                .header("alg", "none").subject(UUID.randomUUID().toString()).claim(JwtConfig.SESSION, familia).build()));
        assertThat(texto("SELECT current_setting('app.session_id', true)")).isEqualTo(familia);
        SecurityContextHolder.clearContext();
        for (int i = 0; i < 20; i++) {
            assertThat(texto("SELECT current_setting('app.session_id', true)")).isNullOrEmpty();
        }
    }

    @Test
    void elActorNoPasaALaSiguienteTransaccion() {
        ingresarComo(UUID.randomUUID().toString());
        texto("SELECT 1::text");
        SecurityContextHolder.clearContext();
        for (int i = 0; i < 20; i++) {          // más que las conexiones del grupo
            assertThat(texto("SELECT fn_app_user_id()::text")).isNull();
        }
    }

    @Test
    void unaSesionSinIdentificadorValidoNoAbreLaTransaccion() {
        ingresarComo("no-es-un-uuid");
        assertThatThrownBy(() -> texto("SELECT 1::text")).isInstanceOf(IllegalStateException.class);
        SecurityContextHolder.clearContext();
        assertThat(texto("SELECT 'sigue funcionando'")).isEqualTo("sigue funcionando");
    }

    @Test
    void unAdministradorLoEsSoloEnSuCanal() throws SQLException {
        ingresarComo(consultaComoPropietario("SELECT id FROM users WHERE role = 'ADMIN'"));
        assertThat(texto("SELECT fn_app_is_admin()::text")).isEqualTo("false");
        assertThat(DbChannel.ADMIN.call(() -> texto("SELECT fn_app_is_admin()::text"))).isEqualTo("true");
    }

    private String texto(String sql) {
        return transaccion.execute(estado -> jdbc.queryForObject(sql, String.class));
    }

    private static void ingresarComo(String usuario) {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(usuario, null, "ROLE_PRUEBA"));
    }
}
