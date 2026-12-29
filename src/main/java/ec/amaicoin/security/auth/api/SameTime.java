package ec.amaicoin.security.auth.api;

import java.time.Duration;

/**
 * Hace que una respuesta tarde lo mismo haya o no algo que hacer (RF-AUT-03.8). Crear una cuenta escribe en la base y un correo
 * que ya la tiene, no: medir la espera diría lo que el 202 calla. Se usa en el controlador, con la transacción ya terminada, para
 * no retener una conexión mientras se espera.
 */
final class SameTime {

    /** Más de lo que tarda el camino largo y menos que los 350 ms de la meta (RNF-REN-01). */
    private static final Duration MINIMO = Duration.ofMillis(250);

    private SameTime() {
    }

    /** También si falla: un error a destiempo diría lo mismo. */
    static void run(Runnable accion) {
        long inicio = System.nanoTime();
        try {
            accion.run();
        } finally {
            esperar(MINIMO.minusNanos(System.nanoTime() - inicio));
        }
    }

    private static void esperar(Duration loQueFalta) {
        try {
            Thread.sleep(loQueFalta);                            // si ya pasó, no espera
        } catch (InterruptedException ex) {                      // el servidor se está apagando
            Thread.currentThread().interrupt();
        }
    }
}
