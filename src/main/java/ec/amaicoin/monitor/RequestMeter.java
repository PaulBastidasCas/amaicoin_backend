package ec.amaicoin.monitor;

import java.util.concurrent.atomic.LongAccumulator;
import java.util.concurrent.atomic.LongAdder;
import org.springframework.stereotype.Component;

/** Cuántas peticiones se atendieron, cuántas tardaron de más y cuántas fallaron, desde el último resumen. */
@Component
public class RequestMeter {

    /** RNF-REN-01. */
    public static final long META_EN_MILISEGUNDOS = 350;

    /** {@code slow}: pasaron de la meta. {@code failed}: respondieron un error del servidor (5xx), también el 503 por lleno. */
    public record RequestSummary(long total, long slow, long failed, long slowestMillis) {
    }

    private final LongAdder total = new LongAdder();
    private final LongAdder lentas = new LongAdder();
    private final LongAdder fallidas = new LongAdder();
    private final LongAccumulator peor = new LongAccumulator(Long::max, 0);

    public void record(long milisegundos, int estado) {
        total.increment();
        peor.accumulate(milisegundos);
        if (milisegundos > META_EN_MILISEGUNDOS) {
            lentas.increment();
        }
        if (estado >= 500) {
            fallidas.increment();
        }
    }

    /** Lo contado hasta ahora; el siguiente resumen empieza de cero. */
    public RequestSummary takeSummary() {
        return new RequestSummary(total.sumThenReset(), lentas.sumThenReset(), fallidas.sumThenReset(), peor.getThenReset());
    }
}
