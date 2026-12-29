package ec.amaicoin.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Base de las pruebas con un PostgreSQL de verdad. Todas comparten un contenedor y una aplicación ya arrancada, así que
 * agregar otra clase casi no cuesta. Testcontainers borra el contenedor al terminar.
 */
@SpringBootTest
@ActiveProfiles("test")
public abstract class DatabaseTest {

    @SuppressWarnings("resource")                    // vive hasta que terminan todas las pruebas
    protected static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:16-alpine").withInitScript("db/roles-de-prueba.sql");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void propiedades(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registro.add("spring.flyway.url", POSTGRES::getJdbcUrl);
        registro.add("spring.flyway.user", POSTGRES::getUsername);
        registro.add("spring.flyway.password", POSTGRES::getPassword);
        registro.add("amaicoin.google.jwk-set-uri", FakeGoogle::jwkSetUri);
    }

    /** Consulta un valor con el usuario indicado, sin pasar por la aplicación. */
    protected static String consulta(String usuario, String clave, String sql) throws SQLException {
        try (Connection conexion = DriverManager.getConnection(POSTGRES.getJdbcUrl(), usuario, clave);
                Statement sentencia = conexion.createStatement();
                ResultSet fila = sentencia.executeQuery(sql)) {
            fila.next();
            return fila.getString(1);
        }
    }

    /** Consulta un valor con el propietario de la base, que no está sujeto a la RLS. */
    protected static String consultaComoPropietario(String sql) throws SQLException {
        return consulta(POSTGRES.getUsername(), POSTGRES.getPassword(), sql);
    }
}
