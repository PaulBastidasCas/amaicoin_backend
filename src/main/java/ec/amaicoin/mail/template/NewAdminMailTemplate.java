package ec.amaicoin.mail.template;

import ec.amaicoin.mail.MailMessage;
import ec.amaicoin.mail.event.NewAdminMail;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/** El aviso de que hay un administrador nuevo. No lleva enlace: quien lo recibe entra al panel por su cuenta. */
@Component
public class NewAdminMailTemplate {

    private static final String HTML = """
            <!DOCTYPE html>
            <html lang="es">
            <body style="font-family: Arial, sans-serif; color: #222; max-width: 480px; margin: 0 auto; padding: 24px">
            <p>Hola, %s:</p>
            <p>%s le dio acceso de administrador a <strong>%s</strong> (%s) en AmaiCoin.</p>
            <p>Si no lo reconoces, desactiva ya esa cuenta en el panel, y también la de quien lo hizo.</p>
            </body>
            </html>
            """;

    public MailMessage render(NewAdminMail correo) {
        String html = HTML.formatted(escapar(correo.fullName()), escapar(correo.addedBy()), escapar(correo.newName()),
                escapar(correo.newEmail()));
        return new MailMessage(correo.to(), correo.fullName(), "Hay un administrador nuevo en AmaiCoin", html, 0, Map.of(),
                "new-admin");
    }

    private static String escapar(String texto) {
        return HtmlUtils.htmlEscape(texto, StandardCharsets.UTF_8.name());
    }
}
