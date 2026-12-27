package ec.amaicoin.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Brevo y el remitente. Una plantilla en 0 usa el texto incorporado. */
@ConfigurationProperties("amaicoin.mail")
public record MailProperties(boolean enabled, String apiKey, String from, String fromName, String replyTo,
        Templates templates) {

    public record Templates(long emailVerify, long accountUnlock, long passwordReset, long pinReset) {
    }
}
