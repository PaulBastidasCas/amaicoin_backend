package ec.amaicoin.mail.template;

import ec.amaicoin.mail.MailMessage;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/** El aviso de que hay pagos sin validar con su turno cerca. No lleva enlace: quien lo recibe entra al panel por su cuenta. */
@Component
public class WaitingReceiptsMailTemplate {

    private static final String HTML = """
            <!DOCTYPE html>
            <html lang="es">
            <body style="font-family: Arial, sans-serif; color: #222; max-width: 480px; margin: 0 auto; padding: 24px">
            <p>Hola, %s:</p>
            <p>%s. La más antigua espera hace <strong>%d minutos</strong>.</p>
            <p>Entra al panel y compara cada una con los movimientos de DeUna: sin validar, esos clientes no pueden retirar su
            pedido.</p>
            <p style="color: #666; font-size: 13px">Si siguen llegando, el próximo aviso sale en una hora.</p>
            </body>
            </html>
            """;

    /** @param urgentes las que esperan y ya tienen su turno cerca */
    public MailMessage render(String para, String nombre, int urgentes, int minutos) {
        String cuantas = urgentes == 1 ? "Hay 1 pago por validar con su turno cerca"
                : "Hay " + urgentes + " pagos por validar con su turno cerca";
        String html = HTML.formatted(HtmlUtils.htmlEscape(nombre, StandardCharsets.UTF_8.name()), cuantas, minutos);
        return new MailMessage(para, nombre, cuantas + " en AmaiCoin", html, 0, Map.of(), "waiting-receipts");
    }
}
