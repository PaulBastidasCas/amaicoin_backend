package ec.amaicoin.support;

import ec.amaicoin.db.error.DbRetry;
import java.sql.SQLException;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.UncategorizedDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Falla las veces que se le pida y anota la transacción de cada intento. */
@Component
@DbRetry
@Transactional
public class ServicioConReintento {

    private final JdbcTemplate jdbc;

    public ServicioConReintento(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<String> ejecutar(int fallos, String estadoSql, List<String> transacciones) {
        transacciones.add(jdbc.queryForObject("SELECT pg_current_xact_id()::text", String.class));
        if (transacciones.size() <= fallos) {
            throw new Falla(new SQLException("prueba", estadoSql));
        }
        return List.copyOf(transacciones);
    }

    private static final class Falla extends UncategorizedDataAccessException {

        Falla(SQLException causa) {
            super("prueba", causa);
        }
    }

    /** La misma excepción que ve quien llama cuando se acaban los intentos. */
    public static Class<? extends DataAccessException> falla() {
        return Falla.class;
    }
}
