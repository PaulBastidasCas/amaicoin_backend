package ec.amaicoin.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.amaicoin.config.PublicCacheProperties;
import ec.amaicoin.web.support.PublicCache;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** RNF-REN-07: lo que es igual para todos se pregunta una vez cada pocos segundos. */
class PublicCacheTest {

    private final AtomicInteger consultas = new AtomicInteger();

    @Test
    void recuerdaPorClaveYHastaQueVence() throws Exception {
        PublicCache cache = nueva(Duration.ofMillis(200));
        assertThat(cache.get("a", consultas::incrementAndGet)).isEqualTo(1);
        assertThat(cache.get("a", consultas::incrementAndGet)).isEqualTo(1);
        assertThat(cache.get(List.of("a", 2), consultas::incrementAndGet)).isEqualTo(2);
        Thread.sleep(250);
        assertThat(cache.get("a", consultas::incrementAndGet)).isEqualTo(3);
    }

    @Test
    void conCeroNoRecuerdaNada() {
        PublicCache cache = nueva(Duration.ZERO);
        cache.get("a", consultas::incrementAndGet);
        assertThat(cache.get("a", consultas::incrementAndGet)).isEqualTo(2);
    }

    /** A la entrada, 200 teléfonos piden lo mismo en el mismo instante. */
    @Test
    void siLleganJuntasPreguntaUnaSola() throws Exception {
        PublicCache cache = nueva(Duration.ofSeconds(30));
        CountDownLatch termina = new CountDownLatch(1);
        List<Integer> respuestas = Collections.synchronizedList(new ArrayList<>());
        List<Thread> hilos = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            hilos.add(Thread.startVirtualThread(() -> respuestas.add(cache.get("a", () -> {
                esperar(termina);
                return consultas.incrementAndGet();
            }))));
        }
        Thread.sleep(100);
        termina.countDown();
        for (Thread hilo : hilos) {
            hilo.join();
        }
        assertThat(respuestas).hasSize(200).containsOnly(1);
    }

    /** El error de una no es la respuesta de las demás, ni se recuerda. */
    @Test
    void unErrorNoSeRecuerda() {
        PublicCache cache = nueva(Duration.ofSeconds(30));
        assertThatThrownBy(() -> cache.get("a", () -> {
            throw new IllegalStateException("sin base");
        })).isInstanceOf(IllegalStateException.class).hasMessage("sin base");
        assertThat(cache.get("a", consultas::incrementAndGet)).isEqualTo(1);
    }

    /** La escuela y la hora vienen en la petición: miles inventadas no llenan la memoria ni dejan de responderse. */
    @Test
    void clavesInventadasNoLaDesbordan() {
        PublicCache cache = nueva(Duration.ofSeconds(30));
        for (int i = 0; i < 5_000; i++) {
            assertThat(cache.get(i, consultas::incrementAndGet)).isEqualTo(i + 1);
        }
        assertThat(cache.get(0, consultas::incrementAndGet)).isEqualTo(1);
        assertThat(cache.get(4_999, consultas::incrementAndGet)).isEqualTo(5_001);
    }

    private static PublicCache nueva(Duration ttl) {
        return new PublicCache(new PublicCacheProperties(ttl));
    }

    private static void esperar(CountDownLatch senal) {
        try {
            senal.await();
        } catch (InterruptedException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
