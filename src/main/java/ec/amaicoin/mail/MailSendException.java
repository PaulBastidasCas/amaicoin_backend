package ec.amaicoin.mail;

/** No se pudo entregar un correo. El mensaje no lleva el destinatario, el enlace ni la clave de Brevo. */
public class MailSendException extends RuntimeException {

    public MailSendException(String message) {
        super(message);
    }
}
