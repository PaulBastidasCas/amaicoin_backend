package ec.amaicoin.support;

import ec.amaicoin.mail.MailMessage;
import ec.amaicoin.mail.MailSender;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/** Guarda los correos en lugar de enviarlos, separados por destinatario. */
@Component
@Primary
public class CorreosDePrueba implements MailSender {

    private final Map<String, BlockingQueue<MailMessage>> buzones = new ConcurrentHashMap<>();

    @Override
    public void send(MailMessage correo) {
        buzon(correo.to()).add(correo);
    }

    /** El siguiente correo que le llegue. Salen en otro hilo, así que espera un poco. */
    public MailMessage siguiente(String destinatario) throws InterruptedException {
        MailMessage correo = buzon(destinatario).poll(10, TimeUnit.SECONDS);
        if (correo == null) {
            throw new AssertionError("No llegó ningún correo");
        }
        return correo;
    }

    /** El token del enlace del siguiente correo. */
    public String token(String destinatario) throws InterruptedException {
        String enlace = siguiente(destinatario).params().get("link").toString();
        return enlace.substring(enlace.indexOf("#token=") + "#token=".length());
    }

    /** Comprueba que no le llegue nada más. */
    public boolean sinMas(String destinatario) throws InterruptedException {
        return buzon(destinatario).poll(500, TimeUnit.MILLISECONDS) == null;
    }

    private BlockingQueue<MailMessage> buzon(String destinatario) {
        return buzones.computeIfAbsent(destinatario, d -> new LinkedBlockingQueue<>());
    }
}
