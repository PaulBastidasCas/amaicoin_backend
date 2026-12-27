package ec.amaicoin.config;

import ec.amaicoin.mail.MailSender;
import ec.amaicoin.mail.brevo.BrevoMailSender;
import ec.amaicoin.mail.brevo.LogOnlyMailSender;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

/** Los correos salen por Brevo solo si están encendidos. Se envían fuera del hilo de la petición. */
@Configuration(proxyBeanMethods = false)
@EnableAsync
public class MailConfig {

    private static final String API = "https://api.brevo.com/v3";
    private static final Duration CONEXION = Duration.ofSeconds(3);
    private static final Duration RESPUESTA = Duration.ofSeconds(10);
    private static final Duration PRIMERA_ESPERA = Duration.ofSeconds(2);

    @Bean
    @ConditionalOnProperty(name = "amaicoin.mail.enabled", havingValue = "true")
    MailSender brevoMailSender(RestClient.Builder http, MailProperties correo) {
        if (!StringUtils.hasText(correo.apiKey()) || !StringUtils.hasText(correo.from())) {
            throw new IllegalStateException("Para enviar correos faltan BREVO_API_KEY o MAIL_FROM");
        }
        SimpleClientHttpRequestFactory conexion = new SimpleClientHttpRequestFactory();
        conexion.setConnectTimeout(CONEXION);
        conexion.setReadTimeout(RESPUESTA);
        return new BrevoMailSender(http.baseUrl(API).requestFactory(conexion), correo, PRIMERA_ESPERA);
    }

    @Bean
    @ConditionalOnProperty(name = "amaicoin.mail.enabled", havingValue = "false", matchIfMissing = true)
    MailSender logOnlyMailSender() {
        return new LogOnlyMailSender();
    }
}
