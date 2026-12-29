package ec.amaicoin.jobs;

import ec.amaicoin.db.channel.DbChannel;
import ec.amaicoin.db.error.DbErrorCode;
import ec.amaicoin.mail.alert.OperationsAlert;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Ejecuta una tarea por el canal de administración y, si falla, avisa: nadie está mirando a esa hora. Si chocó con otra
 * transacción la repite (RNF-REN-04): todas las tareas se pueden repetir sin duplicar nada.
 */
@Component
public class JobRunner {

    private static final Logger log = LoggerFactory.getLogger(JobRunner.class);
    private static final int REINTENTOS = 3;
    private static final long PRIMERA_ESPERA = 500;              // milisegundos; se duplica en cada intento

    private final OperationsAlert avisos;

    public JobRunner(OperationsAlert avisos) {
        this.avisos = avisos;
    }

    /** El error sigue su camino: Spring lo anota en el registro y vuelve a ejecutar la tarea en su siguiente horario. */
    public void run(String tarea, Runnable accion) {
        try (DbChannel.Scope canal = DbChannel.ADMIN.open()) {
            repetirSiChoca(tarea, accion);
        } catch (RuntimeException ex) {
            // Solo el tipo de error: su mensaje puede nombrar a alguien.
            avisos.send("Falló una tarea: " + tarea, "Motivo: " + DbErrorCode.of(ex) + " (" + ex.getClass().getSimpleName()
                    + "). Se repite sola en su siguiente horario; el detalle está en el registro del servidor.");
            throw ex;
        }
    }

    private static void repetirSiChoca(String tarea, Runnable accion) {
        for (int intento = 0; ; intento++) {
            try {
                accion.run();
                return;
            } catch (RuntimeException ex) {
                if (intento == REINTENTOS || !DbErrorCode.isConflict(ex)) {
                    throw ex;
                }
                log.warn("«{}» chocó con otra transacción: se repite", tarea);
                esperar(PRIMERA_ESPERA << intento, ex);
            }
        }
    }

    private static void esperar(long milisegundos, RuntimeException choque) {
        try {
            Thread.sleep(milisegundos);
        } catch (InterruptedException ex) {                      // el servidor se está apagando
            Thread.currentThread().interrupt();
            throw choque;
        }
    }
}
