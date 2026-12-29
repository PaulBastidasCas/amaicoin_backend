package ec.amaicoin.jobs;

import ec.amaicoin.db.channel.DbChannel;
import ec.amaicoin.db.error.DbErrorCode;
import ec.amaicoin.mail.alert.OperationsAlert;
import org.springframework.stereotype.Component;

/** Ejecuta una tarea por el canal de administración y, si falla, avisa: nadie está mirando a esa hora. */
@Component
public class JobRunner {

    private final OperationsAlert avisos;

    public JobRunner(OperationsAlert avisos) {
        this.avisos = avisos;
    }

    /** El error sigue su camino: Spring lo anota en el registro y vuelve a ejecutar la tarea en su siguiente horario. */
    public void run(String tarea, Runnable accion) {
        try (DbChannel.Scope canal = DbChannel.ADMIN.open()) {
            accion.run();
        } catch (RuntimeException ex) {
            // Solo el tipo de error: su mensaje puede nombrar a alguien.
            avisos.send("Falló una tarea: " + tarea, "Motivo: " + DbErrorCode.of(ex) + " (" + ex.getClass().getSimpleName()
                    + "). Se repite sola en su siguiente horario; el detalle está en el registro del servidor.");
            throw ex;
        }
    }
}
