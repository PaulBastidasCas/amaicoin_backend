package ec.amaicoin.security.auth.infrastructure;

import java.text.Normalizer;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Calcula y compara los hashes. Cada uno ocupa 19 MB y un núcleo a propósito, así que solo se hacen tantos a la vez como
 * núcleos haya. Se llama fuera de las transacciones, para no retener una conexión.
 *
 * <p>Los calcula en hilos del sistema y no en el virtual de la petición: Java no interrumpe un hilo virtual que solo calcula, y con
 * un núcleo cada ingreso detendría a todos los demás mientras dura el suyo. A un hilo del sistema sí lo interrumpe.
 */
@Component
public class PasswordHasher {

    private final PasswordEncoder encoder;
    private final String ficticio;
    private final ExecutorService hilos = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors(),
            Thread.ofPlatform().name("hash-", 0).daemon().factory());

    public PasswordHasher(PasswordEncoder encoder) {
        this.encoder = encoder;
        this.ficticio = encoder.encode(UUID.randomUUID().toString());
    }

    public String hash(String clave) {
        return porTurnos(() -> encoder.encode(normalizar(clave)));
    }

    /** Sin hash compara igual contra uno ficticio: el tiempo de respuesta no dice si la cuenta existe. */
    public boolean matches(String clave, String hash) {
        boolean coincide = porTurnos(() -> encoder.matches(normalizar(clave), hash != null ? hash : ficticio));
        return hash != null && coincide;
    }

    /** Una misma letra con tilde puede llegar escrita de dos maneras según el teclado. */
    static String normalizar(String clave) {
        return Normalizer.normalize(clave, Normalizer.Form.NFKC);
    }

    /** Quien llama espera su turno sin ocupar el núcleo. */
    private <T> T porTurnos(Supplier<T> calculo) {
        try {
            return CompletableFuture.supplyAsync(calculo, hilos).join();
        } catch (CompletionException ex) {
            if (ex.getCause() instanceof RuntimeException causa) {
                throw causa;
            }
            throw ex;
        }
    }
}
