package ec.amaicoin.mail.event;

import ec.amaicoin.mail.MailSendException;
import ec.amaicoin.mail.MailSender;
import ec.amaicoin.mail.template.PaymentAccountMailTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Avisa cuando el cambio ya se confirmó. Si el correo falla, queda en el registro: el cambio también está en la bitácora. */
@Component
public class PaymentAccountMailListener {

    private static final Logger log = LoggerFactory.getLogger(PaymentAccountMailListener.class);

    private final PaymentAccountMailTemplate plantilla;
    private final MailSender correos;

    public PaymentAccountMailListener(PaymentAccountMailTemplate plantilla, MailSender correos) {
        this.plantilla = plantilla;
        this.correos = correos;
    }

    @Async
    @TransactionalEventListener
    public void enviar(PaymentAccountMail correo) {
        try {
            correos.send(plantilla.render(correo));
        } catch (MailSendException ex) {
            log.error("ALERTA: cambió la cuenta que recibe los pagos y no se pudo avisar por correo: {}", ex.getMessage());
        }
    }
}
