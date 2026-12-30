package ec.amaicoin.monitor;

import ec.amaicoin.mail.alert.OperationsAlert;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Al encender mide cuánto tarda la base en contestar lo más simple. Una petición va y viene unas tres veces, y mientras un pedido se
 * confirma nadie más aparta ese producto: con el servidor en otra región que Supabase, a 70 ms por viaje, los pedidos de lo más
 * vendido hacen fila y la meta de 350 ms no se cumple.
 */
@Component
public class DatabaseLatencyCheck {

    private static final Logger log = LoggerFactory.getLogger(DatabaseLatencyCheck.class);
    private static final int VIAJES = 5;
    private static final long MAXIMO = 30;                       // milisegundos

    private final JdbcTemplate jdbc;
    private final OperationsAlert avisos;

    public DatabaseLatencyCheck(JdbcTemplate jdbc, OperationsAlert avisos) {
        this.jdbc = jdbc;
        this.avisos = avisos;
    }

    /** Cuenta el viaje más rápido: los primeros incluyen abrir la conexión. */
    @EventListener(ApplicationReadyEvent.class)
    public void measure() {
        long mejor = Long.MAX_VALUE;
        try {
            for (int i = 0; i < VIAJES; i++) {
                long inicio = System.nanoTime();
                jdbc.queryForObject("SELECT 1", Integer.class);
                mejor = Math.min(mejor, Duration.ofNanos(System.nanoTime() - inicio).toMillis());
            }
        } catch (DataAccessException ex) {
            log.warn("No se pudo medir cuánto tarda la base: {}", ex.getClass().getSimpleName());
            return;
        }
        if (mejor <= MAXIMO) {
            log.info("La base responde en {} ms", mejor);
            return;
        }
        log.warn("La base responde en {} ms: no debería pasar de {}. ¿El servidor y Supabase están en la misma región?",
                mejor, MAXIMO);
        avisos.send("La base está lejos del servidor", "Cada consulta tarda " + mejor + " ms solo en ir y volver, y no debería"
                + " pasar de " + MAXIMO + ". Una petición hace unas tres, y a la hora pico el producto"
                + " más pedido se atiende de uno en uno: la app se sentirá lenta. Pon el servidor en la"
                + " misma región que el proyecto de Supabase (README, Publicar en un VPS).");
    }
}
