package ec.amaicoin.mail.template;

import ec.amaicoin.config.MailProperties;
import ec.amaicoin.config.WebProperties;
import ec.amaicoin.domain.enums.AuthTokenPurpose;
import ec.amaicoin.mail.MailMessage;
import ec.amaicoin.mail.event.AuthMail;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/** Los cuatro correos de la cuenta, con su enlace. El token va después de #: el navegador no lo envía al servidor. */
@Component
public class AuthMailTemplates {

    private record Texto(String ruta, String asunto, String mensaje, String boton, String pie) {
    }

    private static final String HTML = """
            <!DOCTYPE html>
            <html lang="es">
            <body style="font-family: Arial, sans-serif; color: #222; max-width: 480px; margin: 0 auto; padding: 24px">
            <p>Hola, %s:</p>
            <p>%s</p>
            <p><a href="%s" style="display: inline-block; padding: 12px 20px; background: #1d4ed8; color: #fff; \
            text-decoration: none; border-radius: 6px">%s</a></p>
            <p>El enlace sirve una sola vez y vence en %d minutos.</p>
            <p style="color: #666; font-size: 13px">%s</p>
            </body>
            </html>
            """;

    private final WebProperties web;
    private final MailProperties.Templates plantillas;

    public AuthMailTemplates(WebProperties web, MailProperties correo) {
        this.web = web;
        this.plantillas = correo.templates();
    }

    public MailMessage render(AuthMail correo) {
        Texto texto = texto(correo.purpose());
        String enlace = web.publicUrl() + texto.ruta() + "#token=" + correo.token();
        String html = HTML.formatted(escapar(correo.fullName()), texto.mensaje(), escapar(enlace), texto.boton(),
                correo.minutes(), texto.pie());
        return new MailMessage(correo.to(), correo.fullName(), texto.asunto(), html, plantilla(correo.purpose()),
                Map.of("name", correo.fullName(), "link", enlace, "minutes", correo.minutes()),
                correo.purpose().name().toLowerCase().replace('_', '-'));
    }

    private static Texto texto(AuthTokenPurpose proposito) {
        return switch (proposito) {
            case EMAIL_VERIFY -> new Texto("/cuenta/confirmar", "Confirma tu correo en AmaiCoin",
                    "Abre este enlace para confirmar tu correo y elegir tu contraseña.", "Confirmar y elegir contraseña",
                    "Si no creaste una cuenta en AmaiCoin, ignora este mensaje.");
            case ACCOUNT_UNLOCK -> new Texto("/cuenta/desbloquear", "Desbloquea tu contraseña de AmaiCoin",
                    "Alguien escribió mal tu contraseña varias veces y la bloqueamos por unos minutos. Si fuiste tú, este"
                            + " enlace te deja intentarlo ya.", "Desbloquear",
                    "Si no fuiste tú, no tienes que hacer nada: nadie entró a tu cuenta.");
            case PASSWORD_RESET -> new Texto("/cuenta/nueva-contrasena", "Elige una contraseña nueva en AmaiCoin",
                    "Abre este enlace para elegir una contraseña nueva. Se cerrarán tus sesiones abiertas.",
                    "Elegir contraseña", "Si no lo pediste, ignora este mensaje: tu contraseña no cambia.");
            case PIN_RESET -> new Texto("/billetera/nuevo-pin", "Define un PIN nuevo en AmaiCoin",
                    "Abre este enlace para definir un PIN nuevo para tu billetera.", "Definir PIN",
                    "Si no lo pediste, ignora este mensaje: tu PIN no cambia.");
        };
    }

    private long plantilla(AuthTokenPurpose proposito) {
        return switch (proposito) {
            case EMAIL_VERIFY -> plantillas.emailVerify();
            case ACCOUNT_UNLOCK -> plantillas.accountUnlock();
            case PASSWORD_RESET -> plantillas.passwordReset();
            case PIN_RESET -> plantillas.pinReset();
        };
    }

    private static String escapar(String texto) {
        return HtmlUtils.htmlEscape(texto, StandardCharsets.UTF_8.name());
    }
}
