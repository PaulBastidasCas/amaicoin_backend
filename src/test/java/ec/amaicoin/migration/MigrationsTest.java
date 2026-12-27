package ec.amaicoin.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Levanta un PostgreSQL real, aplica las migraciones con Flyway y arranca la aplicación contra él. */
@Testcontainers
@SpringBootTest
@ActiveProfiles("test")
class MigrationsTest {

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:16-alpine").withInitScript("db/roles-de-prueba.sql");

    @DynamicPropertySource
    static void propiedades(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registro.add("spring.flyway.url", POSTGRES::getJdbcUrl);
        registro.add("spring.flyway.user", POSTGRES::getUsername);
        registro.add("spring.flyway.password", POSTGRES::getPassword);
    }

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

    private static String consulta(String usuario, String clave, String sql) throws SQLException {
        try (Connection conexion = DriverManager.getConnection(POSTGRES.getJdbcUrl(), usuario, clave);
                Statement sentencia = conexion.createStatement();
                ResultSet fila = sentencia.executeQuery(sql)) {
            fila.next();
            return fila.getString(1);
        }
    }
}
