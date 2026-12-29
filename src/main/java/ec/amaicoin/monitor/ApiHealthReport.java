package ec.amaicoin.monitor;

import ec.amaicoin.mail.alert.OperationsAlert;
import ec.amaicoin.monitor.RequestMeter.RequestSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Cada 5 minutos deja en el registro cómo respondió la API, y escribe a {@code ALERT_EMAIL} si más de 1 de cada 20 peticiones
 * pasó de 350 ms o si falló más del 0,5 % (RNF-REN-01). Con pocas peticiones no avisa: dos lentas de diez no dicen nada.
 */
@Component
public class ApiHealthReport {

    private static final Logger log = LoggerFactory.getLogger(ApiHealthReport.class);
    private static final int MUESTRA = 100;
    private static final int FALLAS = 5;

    private final RequestMeter medidor;
    private final OperationsAlert avisos;

    public ApiHealthReport(RequestMeter medidor, OperationsAlert avisos) {
        this.medidor = medidor;
        this.avisos = avisos;
    }

    @Scheduled(cron = "0 */5 * * * *", zone = "${amaicoin.scheduler.zone}")
    public void report() {
        RequestSummary r = medidor.takeSummary();
        if (r.total() == 0) {
            return;
        }
        String resumen = "%d peticiones en 5 minutos: %d pasaron de %d ms, %d fallaron, la más lenta tardó %d ms".formatted(
                r.total(), r.slow(), RequestMeter.META_EN_MILISEGUNDOS, r.failed(), r.slowestMillis());
        log.info("API: {}", resumen);
        if (r.total() >= MUESTRA && r.slow() * 20 > r.total()) {
            avisos.send("La API responde lento", resumen + ". Mira en el registro qué más pasó a esa hora, el uso del servidor"
                    + " y el panel de Supabase (README, Vigilar).");
        }
        if (r.failed() >= FALLAS && r.failed() * 200 > r.total()) {
            avisos.send("La API está fallando", resumen + ". El detalle de cada falla está en el registro del servidor. Si"
                    + " empezó al publicar una versión, vuelve a la anterior (README, Volver a la versión anterior).");
        }
    }
}
