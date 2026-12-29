package ec.amaicoin.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.amaicoin.support.DatabaseTest;
import ec.amaicoin.support.ServicioConReintento;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** RNF-REN-04: un interbloqueo se repite en otra transacción; lo demás, no. */
class DbRetryTest extends DatabaseTest {

    @Autowired
    ServicioConReintento servicio;

    /** El que usan los servicios que además hacen algo fuera de la base. */
    @Autowired
    TransactionTemplate transaccion;

    @Autowired
    JdbcTemplate jdbc;

    private final List<String> transacciones = new ArrayList<>();

    @Test
    void unInterbloqueoSeRepiteEnOtraTransaccion() {
        assertThat(servicio.ejecutar(2, "40P01", transacciones)).hasSize(3).doesNotHaveDuplicates();
    }

    @Test
    void siPersisteLlegaElErrorOriginal() {
        assertThatThrownBy(() -> servicio.ejecutar(100, "55P03", transacciones))
                .isInstanceOf(ServicioConReintento.falla());
        assertThat(transacciones).hasSize(4);
    }

    @Test
    void unRechazoDelNegocioNoSeRepite() {
        assertThatThrownBy(() -> servicio.ejecutar(100, "AP008", transacciones))
                .isInstanceOf(ServicioConReintento.falla());
        assertThat(transacciones).hasSize(1);
    }

    @Test
    void unaParteDeUnMetodoTambienSeRepite() {
        assertThat(repetir(2, "55P03")).hasSize(3).doesNotHaveDuplicates();

        transacciones.clear();
        assertThatThrownBy(() -> repetir(100, "40001")).isInstanceOf(UncategorizedSQLException.class);
        assertThat(transacciones).hasSize(4);

        transacciones.clear();
        assertThatThrownBy(() -> repetir(100, "AP008")).isInstanceOf(UncategorizedSQLException.class);
        assertThat(transacciones).hasSize(1);
    }

    /** La de adentro ya no sirve: repetirla sola fallaría otra vez. La repite la de afuera, entera. */
    @Test
    void dentroDeOtraTransaccionRepiteSoloLaDeAfuera() {
        List<String> intentos = transaccion.execute(estado -> repetir(1, "40P01"));
        assertThat(intentos).hasSize(2).doesNotHaveDuplicates();
    }

    private List<String> repetir(int fallos, String estadoSql) {
        return transaccion.execute(estado -> {
            transacciones.add(jdbc.queryForObject("SELECT pg_current_xact_id()::text", String.class));
            if (transacciones.size() <= fallos) {
                throw new UncategorizedSQLException("prueba", "SELECT 1", new SQLException("prueba", estadoSql));
            }
            return List.copyOf(transacciones);
        });
    }
}
