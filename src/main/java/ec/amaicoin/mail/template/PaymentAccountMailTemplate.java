package ec.amaicoin.mail.template;

import ec.amaicoin.mail.MailMessage;
import ec.amaicoin.mail.event.PaymentAccountMail;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/** El aviso de que cambió la cuenta que recibe los pagos. No lleva enlace: quien lo recibe entra al panel por su cuenta. */
@Component
public class PaymentAccountMailTemplate {

    private static final String HTML = """
            <!DOCTYPE html>
            <html lang="es">
            <body style="font-family: Arial, sans-serif; color: #222; max-width: 480px; margin: 0 auto; padding: 24px">
            <p>Hola, %s:</p>
            <p>%s cambió %s de la cuenta DeUna que recibe los pagos de AmaiCoin. Ahora es: <strong>%s</strong></p>
            <p>Si no lo reconoces, corrígelo ya en los parámetros del panel y desactiva la cuenta de quien lo hizo.</p>
            </body>
            </html>
            """;

    public MailMessage render(PaymentAccountMail correo) {
        String valor = correo.newValue().isBlank() ? "(vacío)" : correo.newValue();
        String html = HTML.formatted(escapar(correo.fullName()), escapar(correo.changedBy()), correo.changed(), escapar(valor));
        return new MailMessage(correo.to(), correo.fullName(), "Cambió la cuenta que recibe los pagos de AmaiCoin", html, 0,
                Map.of(), "payment-account");
    }

    private static String escapar(String texto) {
        return HtmlUtils.htmlEscape(texto, StandardCharsets.UTF_8.name());
    }
}
