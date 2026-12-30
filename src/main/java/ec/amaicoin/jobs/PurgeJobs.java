package ec.amaicoin.jobs;

import ec.amaicoin.db.api.commerce.CommerceDb;
import ec.amaicoin.db.api.commerce.CommerceDb.StoredReceipt;
import ec.amaicoin.db.api.security.SecurityDb;
import ec.amaicoin.files.FileStorage;
import ec.amaicoin.mail.alert.OperationsAlert;
import java.util.List;
import java.util.function.IntUnaryOperator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Borra lo que ya no hay que conservar: datos de seguridad viejos, cuentas que nadie confirmó y capturas con el plazo
 * vencido. Todo por lotes, porque cada consulta tiene 5 segundos: lo borrado queda borrado aunque el siguiente lote falle.
 */
@Component
public class PurgeJobs {

    private static final Logger log = LoggerFactory.getLogger(PurgeJobs.class);
    private static final int FILAS = 2_000;
    private static final int LOTE = 200;

    private final JobRunner tareas;
    private final SecurityDb seguridad;
    private final CommerceDb comercio;
    private final FileStorage archivos;
    private final OperationsAlert avisos;

    public PurgeJobs(JobRunner tareas, SecurityDb seguridad, CommerceDb comercio, FileStorage archivos, OperationsAlert avisos) {
        this.tareas = tareas;
        this.seguridad = seguridad;
        this.comercio = comercio;
        this.archivos = archivos;
        this.avisos = avisos;
    }

    @Scheduled(cron = "0 0 3 * * *", zone = "${amaicoin.scheduler.zone}")
    public void purgeSecurityData() {
        tareas.run("borrar intentos, enlaces y sesiones viejos", () -> porLotes(FILAS, seguridad::purgeSecurityData));
    }

    @Scheduled(cron = "0 15 3 * * *", zone = "${amaicoin.scheduler.zone}")
    public void purgeUnverifiedAccounts() {
        tareas.run("borrar cuentas sin confirmar", () -> porLotes(LOTE, seguridad::purgeUnverifiedAccounts));
    }

    /** Primero las borra del almacenamiento y después lo confirma en la base: si algo falla, se reintenta otro día. */
    @Scheduled(cron = "0 30 3 * * *", zone = "${amaicoin.scheduler.zone}")
    public void purgeReceipts() {
        tareas.run("borrar capturas vencidas", this::borrarCapturas);
    }

    private static void porLotes(int lote, IntUnaryOperator borrar) {
        int borradas;
        do {
            borradas = borrar.applyAsInt(lote);
        } while (borradas == lote);
    }

    /** Las que no se pudieron borrar vuelven en el lote siguiente: se sigue mientras alguna se borre. */
    private void borrarCapturas() {
        List<StoredReceipt> lote;
        List<StoredReceipt> borradas;
        do {
            lote = comercio.receiptsToPurge(LOTE);
            borradas = lote.stream().filter(captura -> archivos.deleteReceipt(captura.url())).toList();
            comercio.markReceiptsPurged(borradas.stream().map(StoredReceipt::orderId).toList());
        } while (lote.size() == LOTE && !borradas.isEmpty());
        int quedan = lote.size() - borradas.size();
        if (quedan > 0) {
            String cuantas = quedan + (lote.size() == LOTE ? " o más" : "");
            log.warn("No se pudieron borrar {} capturas vencidas", cuantas);
            avisos.send("Quedaron capturas vencidas sin borrar", "Cloudinary no confirmó el borrado de " + cuantas
                    + " capturas de pagos que ya cumplieron su plazo. Se intenta otra vez mañana; si se repite, revisa"
                    + " CLOUDINARY_URL y el estado de Cloudinary.");
        }
    }
}
