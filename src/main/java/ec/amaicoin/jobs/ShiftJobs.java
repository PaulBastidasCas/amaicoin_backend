package ec.amaicoin.jobs;

import ec.amaicoin.db.api.commerce.CommerceDb;
import ec.amaicoin.db.api.commerce.CommerceDb.ForgottenCashSession;
import ec.amaicoin.mail.alert.OperationsAlert;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Vence los pedidos que nadie retiró o validó a tiempo y las partidas sin terminar, y avisa de las cajas sin cerrar (RF-TUR-01 y
 * RF-TUR-02).
 */
@Component
public class ShiftJobs {

    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final JobRunner tareas;
    private final CommerceDb db;
    private final OperationsAlert avisos;

    public ShiftJobs(JobRunner tareas, CommerceDb db, OperationsAlert avisos) {
        this.tareas = tareas;
        this.db = db;
        this.avisos = avisos;
    }

    @Scheduled(cron = "0 */5 * * * *", zone = "${amaicoin.scheduler.zone}")
    public void closeFinishedShifts() {
        tareas.run("vencer pedidos sin retirar", db::closeFinishedShifts);
    }

    /** Después del último turno, cuando todavía se puede contar el dinero de ese día. */
    @Scheduled(cron = "0 0 20 * * *", zone = "${amaicoin.scheduler.zone}")
    public void alertForgottenCashSessions() {
        tareas.run("avisar de cajas sin cerrar", this::avisarDeCajas);
    }

    private void avisarDeCajas() {
        List<ForgottenCashSession> abiertas = db.forgottenCashSessions();
        if (!abiertas.isEmpty()) {
            avisos.send("Hay cajas sin cerrar", "Siguen abiertas aunque su turno ya terminó: " + abiertas.stream()
                    .map(caja -> caja.cartName() + ", " + caja.slotName() + " del " + DIA.format(caja.serviceDate()))
                    .collect(Collectors.joining("; ")) + ". Ciérralas en el panel con el dinero contado.");
        }
    }
}
