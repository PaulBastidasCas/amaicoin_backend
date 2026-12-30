package ec.amaicoin.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import ec.amaicoin.config.MailProperties;
import ec.amaicoin.config.WebProperties;
import ec.amaicoin.domain.enums.AuthTokenPurpose;
import ec.amaicoin.mail.brevo.BrevoMailSender;
import ec.amaicoin.mail.event.AuthMail;
import ec.amaicoin.mail.template.AuthMailTemplates;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** CP-82: lo que recibe Brevo, cuándo se reintenta y qué no llega a los registros. */
@ExtendWith(OutputCaptureExtension.class)
class BrevoMailSenderTest {

    private static final String URL = "https://api.brevo.com/v3/smtp/email";
    private static final String CLAVE = "xkeysib-secreta";
    private static final String TOKEN = "token-secreto";

    private MockRestServiceServer brevo;

    @Test
    void enviaElTextoIncorporadoConElNombreEscapado() {
        MailSender correos = correos(0);
        brevo.expect(requestTo(URL))
                .andExpect(header("api-key", CLAVE))
                .andExpect(jsonPath("$.sender.email").value("no-responder@amaicoin.example"))
                .andExpect(jsonPath("$.to[0].email").value("ana@example.com"))
                .andExpect(jsonPath("$.subject").value("Elige una contraseña nueva en AmaiCoin"))
                .andExpect(jsonPath("$.tags[0]").value("password-reset"))
                .andExpect(jsonPath("$.headers.idempotencyKey").isNotEmpty())
                .andExpect(jsonPath("$.templateId").doesNotExist())
                .andRespond(withStatus(HttpStatus.CREATED));
        MailMessage correo = correo(0);
        assertThat(correo.html())
                .contains("Hola, Ana &lt;b&gt;:", "https://app.example/cuenta/nueva-contrasena#token=" + TOKEN, "30 minutos");
        correos.send(correo);
        brevo.verify();
    }

    /** Brevo rechaza el correo entero si el nombre pasa de 70, y una cuenta admite 120. */
    @Test
    void unNombreLargoSeRecortaSinPartirUnEmoji() {
        MailSender correos = correos(0);
        String largo = "Ana ".repeat(17) + "A🍭🍭🍭🍭🍭";                      // 74 caracteres
        brevo.expect(requestTo(URL)).andExpect(jsonPath("$.to[0].name").value("Ana ".repeat(17) + "A🍭"))
                .andRespond(withStatus(HttpStatus.CREATED));
        correos.send(correo(0, largo));
        brevo.verify();
    }

    @Test
    void conPlantillaPasaLosDatosYNoElHtml() {
        MailSender correos = correos(7);
        brevo.expect(requestTo(URL))
                .andExpect(jsonPath("$.templateId").value(7))
                .andExpect(jsonPath("$.params.minutes").value(30))
                .andExpect(jsonPath("$.params.link").value("https://app.example/cuenta/nueva-contrasena#token=" + TOKEN))
                .andExpect(jsonPath("$.htmlContent").doesNotExist())
                .andRespond(withStatus(HttpStatus.CREATED));
        correos.send(correo(7));
        brevo.verify();
    }

    @Test
    void reintentaSiBrevoEstaOcupadoOCaido() {
        MailSender correos = correos(0);
        brevo.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        brevo.expect(requestTo(URL)).andRespond(withException(new IOException("sin red")));
        brevo.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.CREATED));
        assertThatCode(() -> correos.send(correo(0))).doesNotThrowAnyException();
        brevo.verify();
    }

    @Test
    void seRindeAlTercerIntento() {
        MailSender correos = correos(0);
        for (int i = 0; i < 3; i++) {
            brevo.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        }
        assertThatThrownBy(() -> correos.send(correo(0))).isInstanceOf(MailSendException.class)
                .hasMessageContaining("502").hasMessageContaining("3 intentos");
        brevo.verify();
    }

    @Test
    void unaClaveInvalidaNoSeReintentaNiSeEscribeEnLosRegistros(CapturedOutput registros) {
        MailSender correos = correos(0);
        brevo.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED).contentType(MediaType.APPLICATION_JSON)
                .body("{\"code\":\"unauthorized\",\"message\":\"Key not found for ana@example.com\"}"));
        assertThatThrownBy(() -> correos.send(correo(0))).hasMessage("Brevo respondió 401 unauthorized");
        brevo.verify();
        assertThat(registros.getAll()).doesNotContain(CLAVE, TOKEN, "ana@example.com");
        assertThat(correo(0).toString()).doesNotContain(TOKEN, "ana@example.com");
    }

    private MailSender correos(long plantilla) {
        RestClient.Builder http = RestClient.builder().baseUrl("https://api.brevo.com/v3");
        brevo = MockRestServiceServer.bindTo(http).build();
        return new BrevoMailSender(http, propiedades(plantilla), Duration.ZERO);
    }

    private static MailMessage correo(long plantilla) {
        return correo(plantilla, "Ana <b>");
    }

    private static MailMessage correo(long plantilla, String nombre) {
        return new AuthMailTemplates(new WebProperties("https://app.example", List.of()), propiedades(plantilla))
                .render(new AuthMail(AuthTokenPurpose.PASSWORD_RESET, "ana@example.com", nombre, TOKEN, 30));
    }

    private static MailProperties propiedades(long plantilla) {
        return new MailProperties(true, CLAVE, "no-responder@amaicoin.example", "AmaiCoin", "",
                new MailProperties.Templates(0, 0, plantilla, 0));
    }
}
