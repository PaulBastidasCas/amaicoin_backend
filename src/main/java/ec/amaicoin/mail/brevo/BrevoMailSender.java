package ec.amaicoin.mail.brevo;

import ec.amaicoin.config.MailProperties;
import ec.amaicoin.mail.MailMessage;
import ec.amaicoin.mail.MailSendException;
import ec.amaicoin.mail.MailSender;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Envía por la API REST de Brevo. Reintenta solo lo que puede arreglarse solo: demasiadas peticiones (429), una caída de
 * Brevo (5xx) o un corte de red. Los reintentos llevan la misma clave, para que no llegue dos veces.
 */
public class BrevoMailSender implements MailSender {

    private static final Logger log = LoggerFactory.getLogger(BrevoMailSender.class);
    private static final int INTENTOS = 3;
    private static final int NOMBRE_MAXIMO = 70;                 // Brevo rechaza el correo entero si pasa
    private static final Pattern CODIGO = Pattern.compile("\"code\"\\s*:\\s*\"(\\w{1,60})\"");

    private final RestClient http;
    private final MailProperties propiedades;
    private final Duration primeraEspera;

    public BrevoMailSender(RestClient.Builder http, MailProperties propiedades, Duration primeraEspera) {
        this.http = http.defaultHeader("api-key", propiedades.apiKey()).build();
        this.propiedades = propiedades;
        this.primeraEspera = primeraEspera;
    }

    @Override
    public void send(MailMessage correo) {
        Map<String, Object> cuerpo = cuerpo(correo);
        for (int intento = 1; intento <= INTENTOS; intento++) {
            String falla;
            try {
                http.post().uri("/smtp/email").contentType(MediaType.APPLICATION_JSON).body(cuerpo)
                        .retrieve().toBodilessEntity();
                log.info("Correo enviado: {}", correo.tag());
                return;
            } catch (RestClientResponseException ex) {
                falla = "Brevo respondió " + ex.getStatusCode().value() + codigo(ex.getResponseBodyAsString());
                if (!seArreglaSolo(ex.getStatusCode())) {
                    throw new MailSendException(falla);
                }
            } catch (ResourceAccessException ex) {
                falla = "Brevo no respondió";
            }
            if (intento == INTENTOS) {
                throw new MailSendException(falla + " en " + INTENTOS + " intentos");
            }
            log.warn("{}: se reintenta el correo {}", falla, correo.tag());
            esperar(primeraEspera.multipliedBy(intento));
        }
    }

    private Map<String, Object> cuerpo(MailMessage correo) {
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("sender", Map.of("email", propiedades.from(), "name", propiedades.fromName()));
        cuerpo.put("to", List.of(Map.of("email", correo.to(), "name", nombre(correo.name()))));
        if (StringUtils.hasText(propiedades.replyTo())) {
            cuerpo.put("replyTo", Map.of("email", propiedades.replyTo()));
        }
        if (correo.templateId() > 0) {
            cuerpo.put("templateId", correo.templateId());
            cuerpo.put("params", correo.params());
        } else {
            cuerpo.put("subject", correo.subject());
            cuerpo.put("htmlContent", correo.html());
        }
        cuerpo.put("tags", List.of(correo.tag()));
        cuerpo.put("headers", Map.of("idempotencyKey", UUID.randomUUID().toString()));
        return cuerpo;
    }

    /** Un nombre puede tener hasta 120 caracteres. Se corta sin partir un emoji. */
    private static String nombre(String completo) {
        return completo.codePointCount(0, completo.length()) <= NOMBRE_MAXIMO ? completo
                : completo.substring(0, completo.offsetByCodePoints(0, NOMBRE_MAXIMO)).strip();
    }

    private static boolean seArreglaSolo(HttpStatusCode estado) {
        return estado.value() == HttpStatus.TOO_MANY_REQUESTS.value() || estado.is5xxServerError();
    }

    /** Solo el código del error: el mensaje de Brevo puede repetir el correo del destinatario. */
    private static String codigo(String respuesta) {
        Matcher codigo = CODIGO.matcher(respuesta);
        return codigo.find() ? " " + codigo.group(1) : "";
    }

    private static void esperar(Duration tiempo) {
        try {
            Thread.sleep(tiempo);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new MailSendException("El servidor se apagó antes de enviar el correo");
        }
    }
}
