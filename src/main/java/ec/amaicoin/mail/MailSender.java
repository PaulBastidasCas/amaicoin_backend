package ec.amaicoin.mail;

/** Entrega un correo o lanza {@link MailSendException}. */
public interface MailSender {

    void send(MailMessage correo);
}
