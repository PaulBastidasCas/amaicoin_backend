package ec.amaicoin.mail.alert;

import ec.amaicoin.config.AlertProperties;
import ec.amaicoin.mail.MailMessage;
import ec.amaicoin.mail.MailSendException;
import ec.amaicoin.mail.MailSender;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

/**
 * Le escribe a {@code ALERT_EMAIL} cuando algo falla sin que nadie lo vea. Del mismo asunto, un correo cada 6 horas como
 * mucho: una tarea que falla cada 5 minutos no debe agotar los correos del día. Si se cae el servidor entero no sale nada:
 * eso lo vigila alguien de afuera (README, Publicar).
 */
@Component
public class OperationsAlert {

    private static final Logger log = LoggerFactory.getLogger(OperationsAlert.class);
    private static final Duration PAUSA = Duration.ofHours(6);
    private static final String HTML = """
            <!DOCTYPE html>
            <html lang="es">
            <body style="font-family: Arial, sans-serif; color: #222; max-width: 480px; margin: 0 auto; padding: 24px">
            <p><strong>%s</strong></p>
            <p>%s</p>
            <p style="color: #666; font-size: 13px">Si sigue pasando, el próximo aviso llega en 6 horas.</p>
            </body>
            </html>
            """;

    private final MailSender correos;
    private final String destino;
    private final Map<String, Instant> avisados = new HashMap<>();

    public OperationsAlert(MailSender correos, AlertProperties avisos) {
        this.correos = correos;
        this.destino = avisos.email();
        if (!StringUtils.hasText(destino)) {
            log.warn("Sin ALERT_EMAIL, si falla una tarea programada solo se ve en este registro");
        }
    }

    /** @param detalle sin datos de nadie: viaja por correo */
    @Async
    public void send(String asunto, String detalle) {
        if (!StringUtils.hasText(destino) || !leToca(asunto)) {
            return;
        }
        String html = HTML.formatted(escapar(asunto), escapar(detalle));
        try {
            correos.send(new MailMessage(destino, "AmaiCoin", "AmaiCoin: " + asunto, html, 0, Map.of(), "operations"));
        } catch (MailSendException ex) {
            olvidar(asunto);
            log.error("No se pudo avisar por correo «{}»: {}", asunto, ex.getMessage());
        }
    }

    private synchronized boolean leToca(String asunto) {
        Instant ahora = Instant.now();
        Instant ultimo = avisados.get(asunto);
        if (ultimo != null && ultimo.plus(PAUSA).isAfter(ahora)) {
            return false;
        }
        avisados.put(asunto, ahora);
        return true;
    }

    /** No llegó: el siguiente fallo lo intenta otra vez. */
    private synchronized void olvidar(String asunto) {
        avisados.remove(asunto);
    }

    private static String escapar(String texto) {
        return HtmlUtils.htmlEscape(texto, StandardCharsets.UTF_8.name());
    }
}
