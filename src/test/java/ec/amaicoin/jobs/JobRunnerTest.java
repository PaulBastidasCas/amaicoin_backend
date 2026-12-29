package ec.amaicoin.jobs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.amaicoin.config.AlertProperties;
import ec.amaicoin.db.channel.DbChannel;
import ec.amaicoin.mail.MailMessage;
import ec.amaicoin.mail.alert.OperationsAlert;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.QueryTimeoutException;

/** Una tarea que falla de madrugada avisa por correo, y el error no se traga. */
class JobRunnerTest {

    private final List<MailMessage> enviados = new ArrayList<>();
    private final JobRunner tareas =
            new JobRunner(new OperationsAlert(enviados::add, new AlertProperties("jefe@example.com")));

    @Test
    void laTareaUsaElCanalDeAdministracionYNoAvisaSiSaleBien() {
        List<DbChannel> canales = new ArrayList<>();
        tareas.run("prueba", () -> canales.add(DbChannel.current()));
        assertThat(canales).containsExactly(DbChannel.ADMIN);
        assertThat(DbChannel.current()).isEqualTo(DbChannel.COMMON);
        assertThat(enviados).isEmpty();
    }

    /** RNF-REN-04: un choque a medianoche no debe dejar un ranking sin cerrar. */
    @Test
    void siChocaConOtraTransaccionSeRepite() {
        AtomicInteger veces = new AtomicInteger();
        tareas.run("cerrar el ranking", () -> {
            if (veces.incrementAndGet() == 1) {
                throw new CannotAcquireLockException("ocupado", new SQLException("ocupado", "55P03"));
            }
        });
        assertThat(veces).hasValue(2);
        assertThat(enviados).isEmpty();
    }

    @Test
    void siFallaAvisaSinContarElDetalle() {
        QueryTimeoutException error =
                new QueryTimeoutException("ana@gmail.com", new SQLException("ana@gmail.com", "57014"));
        assertThatThrownBy(() -> tareas.run("borrar capturas", () -> {
            throw error;
        })).isSameAs(error);
        assertThat(DbChannel.current()).isEqualTo(DbChannel.COMMON);
        assertThat(enviados).singleElement().satisfies(correo -> {
            assertThat(correo.subject()).isEqualTo("AmaiCoin: Falló una tarea: borrar capturas");
            assertThat(correo.html()).contains("BUSY", "QueryTimeoutException").doesNotContain("ana@gmail.com");
        });
    }
}
