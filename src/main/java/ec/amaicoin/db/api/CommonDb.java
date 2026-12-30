package ec.amaicoin.db.api;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Lo que usa más de un módulo: la hora de la base, los parámetros, las reglas que se comprueban al final y a quién avisar. Las
 * funciones de un solo módulo están en la clase de ese módulo.
 */
@Component
public class CommonDb {

    /** Un administrador al que se le avisa. {@code isActor}: es el que hizo el cambio; nadie, si avisa una tarea programada. */
    public record AlertRecipient(String email, String fullName, boolean isActor) {
    }

    private final JdbcTemplate jdbc;

    public CommonDb(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** La hora de la base. Los plazos se miden con ella y no con la de cada servidor. */
    public OffsetDateTime now() {
        return jdbc.queryForObject("SELECT clock_timestamp()", OffsetDateTime.class);
    }

    /** La fecha de hoy en Ecuador. */
    public LocalDate today() {
        return jdbc.queryForObject("SELECT fn_local_today()", LocalDate.class);
    }

    /** El instante en que empieza ese día en Ecuador. */
    public OffsetDateTime midnight(LocalDate day) {
        return jdbc.queryForObject("SELECT fn_local_midnight(?)", OffsetDateTime.class, day);
    }

    /** Un parámetro entero de app_settings. */
    public int intSetting(String clave) {
        return jdbc.queryForObject("SELECT fn_setting_int(?)", Integer.class, clave);
    }

    /** Los administradores activos, para avisarles de un cambio delicado o de lo que espera por ellos. */
    public List<AlertRecipient> adminAlertRecipients() {
        return DbCall.of("fn_admin_alert_recipients").list(jdbc, (fila, n) -> new AlertRecipient(fila.getString("email"),
                fila.getString("full_name"), fila.getBoolean("is_actor")));       // sin actor llega vacío: es falso
    }

    /** Comprueba ya las reglas que la base deja para el final: así su error llega con su mensaje. */
    public void checkDeferredRules() {
        jdbc.execute("SET CONSTRAINTS ALL IMMEDIATE");
    }
}
