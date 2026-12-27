package ec.amaicoin.mail.brevo;

import ec.amaicoin.mail.MailMessage;
import ec.amaicoin.mail.MailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Para desarrollo: no envía nada. El enlace se ve en la consola solo con el nivel debug, que enciende el perfil dev. */
public class LogOnlyMailSender implements MailSender {

    private static final Logger log = LoggerFactory.getLogger(LogOnlyMailSender.class);

    @Override
    public void send(MailMessage correo) {
        log.info("Correo sin enviar (MAIL_ENABLED=false): {}", correo.tag());
        log.debug("Enlace: {}", correo.params().get("link"));
    }
}
