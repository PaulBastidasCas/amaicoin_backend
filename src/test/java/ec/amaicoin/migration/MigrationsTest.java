package ec.amaicoin.migration;

import static org.assertj.core.api.Assertions.assertThat;

import ec.amaicoin.support.DatabaseTest;
import java.sql.SQLException;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Levanta un PostgreSQL real, aplica las migraciones con Flyway y arranca la aplicación contra él. */
class MigrationsTest extends DatabaseTest {

    @Autowired
    Flyway flyway;

    @Test
    void lasMigracionesQuedanAplicadasYRepetirNoCambiaNada() {
        assertThat(flyway.info().applied()).hasSizeGreaterThanOrEqualTo(3);   // V1, V2 y R; cada V nueva suma una
        assertThat(flyway.info().pending()).isEmpty();
        assertThat(flyway.migrate().migrationsExecuted).isZero();
    }

    @Test
    void elRolDeAdministradorSoloValeEnSuCanal() throws SQLException {
        assertThat(consulta("amaicoin_backend", "comun_prueba", "SELECT fn_is_admin_channel()")).isEqualTo("f");
        assertThat(consulta("amaicoin_backend_admin", "admin_prueba", "SELECT fn_is_admin_channel()")).isEqualTo("t");
    }
}
