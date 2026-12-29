package ec.amaicoin.mail;

import static org.assertj.core.api.Assertions.assertThat;

import ec.amaicoin.config.AlertProperties;
import ec.amaicoin.mail.alert.OperationsAlert;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Un fallo del servidor llega a quien lo cuida, sin agotar los correos del día. */
class OperationsAlertTest {

    private final List<MailMessage> enviados = new ArrayList<>();

    @Test
    void delMismoAsuntoSaleUnSoloCorreo() {
        OperationsAlert avisos = new OperationsAlert(enviados::add, new AlertProperties("jefe@example.com"));
        for (int i = 0; i < 5; i++) {
            avisos.send("Falló una tarea", "Motivo: <BUSY>");
        }
        avisos.send("Se llenó el tope", "Hoy");
        assertThat(enviados).extracting(MailMessage::subject)
                .containsExactly("AmaiCoin: Falló una tarea", "AmaiCoin: Se llenó el tope");
        assertThat(enviados.getFirst().to()).isEqualTo("jefe@example.com");
        assertThat(enviados.getFirst().html()).contains("Motivo: &lt;BUSY&gt;");
    }

    @Test
    void siElCorreoNoSaleElSiguienteFalloLoIntentaOtraVez() {
        List<MailMessage> intentos = new ArrayList<>();
        OperationsAlert avisos = new OperationsAlert(correo -> {
            intentos.add(correo);
            throw new MailSendException("Brevo no respondió");
        }, new AlertProperties("jefe@example.com"));
        avisos.send("Falló una tarea", "Motivo");
        avisos.send("Falló una tarea", "Motivo");
        assertThat(intentos).hasSize(2);
    }

    @Test
    void sinDestinatarioNoEnviaNada() {
        new OperationsAlert(enviados::add, new AlertProperties("")).send("Falló una tarea", "Motivo");
        assertThat(enviados).isEmpty();
    }
}
