package ec.amaicoin.jobs;

import ec.amaicoin.db.api.CommonDb;
import ec.amaicoin.db.api.CommonDb.AlertRecipient;
import ec.amaicoin.db.api.commerce.CommerceDb;
import ec.amaicoin.db.api.commerce.CommerceDb.ReceiptsWaiting;
import ec.amaicoin.db.api.commerce.CommerceDb.StoredReceipt;
import ec.amaicoin.files.FileStorage;
import ec.amaicoin.mail.MailSendException;
import ec.amaicoin.mail.MailSender;
import ec.amaicoin.mail.template.WaitingReceiptsMailTemplate;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Los pagos con DeUna que esperan a alguien: suelta los pedidos cuya captura no llegó, para que otro pueda comprar ese producto,
 * escribe a los administradores si hay capturas sin validar con su turno cerca, y termina de borrar las que se cambiaron por otra
 * (RF-PAG-01.17, RF-PAG-01.20 y RF-PAG-01.21).
 */
@Component
public class ReceiptJobs {

    private static final Logger log = LoggerFactory.getLogger(ReceiptJobs.class);
    private static final int REEMPLAZADAS = 20;
    private static final Duration PAUSA = Duration.ofHours(1);   // el plan gratuito de Brevo da 300 correos al día para todo

    private final JobRunner tareas;
    private final CommerceDb db;
    private final CommonDb comun;
    private final WaitingReceiptsMailTemplate plantilla;
    private final MailSender correos;
    private final FileStorage archivos;
    private volatile Instant ultimoAviso = Instant.EPOCH;

    public ReceiptJobs(JobRunner tareas, CommerceDb db, CommonDb comun, WaitingReceiptsMailTemplate plantilla, MailSender correos,
            FileStorage archivos) {
        this.tareas = tareas;
        this.db = db;
        this.comun = comun;
        this.plantilla = plantilla;
        this.correos = correos;
        this.archivos = archivos;
    }

    /** Al medio minuto, para no coincidir con las tareas que empiezan en punto. */
    @Scheduled(cron = "30 * * * * *", zone = "${amaicoin.scheduler.zone}")
    public void expireHolds() {
        tareas.run("soltar pedidos sin captura", db::expireReceiptHolds);
    }

    /** Las que un cliente cambió por otra y no se confirmó que se borraran: casi siempre no hay ninguna. */
    @Scheduled(cron = "15 * * * * *", zone = "${amaicoin.scheduler.zone}")
    public void deleteDiscarded() {
        tareas.run("borrar capturas reemplazadas", this::borrarReemplazadas);
    }

    @Scheduled(cron = "45 1/5 * * * *", zone = "${amaicoin.scheduler.zone}")
    public void alertWaiting() {
        tareas.run("avisar de capturas por validar", this::avisar);
    }

    private void borrarReemplazadas() {
        for (StoredReceipt captura : db.discardedReceipts(REEMPLAZADAS)) {
            if (archivos.deleteReceipt(captura.url())) {
                db.forgetDiscardedReceipt(captura.orderId(), captura.url());
            }
        }
    }

    private void avisar() {
        if (ultimoAviso.plus(PAUSA).isAfter(Instant.now())) {
            return;
        }
        ReceiptsWaiting espera = db.receiptsWaiting();
        if (espera.urgent() == 0) {
            return;
        }
        for (AlertRecipient admin : comun.adminAlertRecipients()) {
            try {
                correos.send(plantilla.render(admin.email(), admin.fullName(), espera.urgent(), espera.oldestMinutes()));
                ultimoAviso = Instant.now();
            } catch (MailSendException ex) {
                log.error("ALERTA: hay {} capturas urgentes sin validar y no se pudo avisar por correo: {}", espera.urgent(),
                        ex.getMessage());
            }
        }
    }
}
