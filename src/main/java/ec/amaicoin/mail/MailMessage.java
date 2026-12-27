package ec.amaicoin.mail;

import java.util.Map;

/**
 * Un correo listo para enviar. Con {@code templateId} mayor que 0, Brevo usa su plantilla y le pasa {@code params}; con 0
 * van el asunto y el HTML.
 */
public record MailMessage(String to, String name, String subject, String html, long templateId,
        Map<String, Object> params, String tag) {

    /** Sin el destinatario ni el enlace, por si termina en un registro. */
    @Override
    public String toString() {
        return "MailMessage[tag=" + tag + "]";
    }
}
