package ec.amaicoin.jobs;

import ec.amaicoin.db.api.DbApi;
import ec.amaicoin.db.api.DbApi.AlertRecipient;
import ec.amaicoin.db.api.DbApi.ReceiptsWaiting;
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
 * y escribe a los administradores si hay capturas sin validar con su turno cerca (RF-PAG-01.17 y RF-PAG-01.20).
 */
@Component
public class ReceiptJobs {

    private static final Logger log = LoggerFactory.getLogger(ReceiptJobs.class);
    private static final Duration PAUSA = Duration.ofHours(1);   // el plan gratuito de Brevo da 300 correos al día para todo

    private final JobRunner tareas;
    private final DbApi db;
    private final WaitingReceiptsMailTemplate plantilla;
    private final MailSender correos;
    private volatile Instant ultimoAviso = Instant.EPOCH;

    public ReceiptJobs(JobRunner tareas, DbApi db, WaitingReceiptsMailTemplate plantilla, MailSender correos) {
        this.tareas = tareas;
        this.db = db;
        this.plantilla = plantilla;
        this.correos = correos;
    }

    /** Al medio minuto, para no coincidir con las tareas que empiezan en punto. */
    @Scheduled(cron = "30 * * * * *", zone = "${amaicoin.scheduler.zone}")
    public void expireHolds() {
        tareas.run("soltar pedidos sin captura", db::expireReceiptHolds);
    }

    @Scheduled(cron = "45 1/5 * * * *", zone = "${amaicoin.scheduler.zone}")
    public void alertWaiting() {
        tareas.run("avisar de capturas por validar", this::avisar);
    }

    private void avisar() {
        if (ultimoAviso.plus(PAUSA).isAfter(Instant.now())) {
            return;
        }
        ReceiptsWaiting espera = db.receiptsWaiting();
        if (espera.urgent() == 0) {
            return;
        }
        for (AlertRecipient admin : db.adminAlertRecipients()) {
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
