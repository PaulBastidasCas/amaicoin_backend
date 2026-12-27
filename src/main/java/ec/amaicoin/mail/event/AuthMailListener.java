package ec.amaicoin.mail.event;

import ec.amaicoin.mail.MailSendException;
import ec.amaicoin.mail.MailSender;
import ec.amaicoin.mail.template.AuthMailTemplates;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Envía el correo cuando la transacción ya se confirmó, en otro hilo: si se deshace, no sale un enlace que no sirve, y si
 * Brevo se cae, la petición no se entera. Si no llega, el usuario pide otro.
 */
@Component
public class AuthMailListener {

    private static final Logger log = LoggerFactory.getLogger(AuthMailListener.class);

    private final AuthMailTemplates plantillas;
    private final MailSender correos;

    public AuthMailListener(AuthMailTemplates plantillas, MailSender correos) {
        this.plantillas = plantillas;
        this.correos = correos;
    }

    @Async
    @TransactionalEventListener
    public void enviar(AuthMail correo) {
        try {
            correos.send(plantillas.render(correo));
        } catch (MailSendException ex) {
            log.error("No se envió el correo {}: {}", correo.purpose(), ex.getMessage());
        }
    }
}
