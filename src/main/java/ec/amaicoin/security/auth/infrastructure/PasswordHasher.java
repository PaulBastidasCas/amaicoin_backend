package ec.amaicoin.security.auth.infrastructure;

import java.text.Normalizer;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Calcula y compara los hashes. Cada uno ocupa 19 MB y un núcleo a propósito, así que solo se hacen tantos a la vez como
 * núcleos haya. Se llama fuera de las transacciones, para no retener una conexión.
 */
@Component
public class PasswordHasher {

    private final PasswordEncoder encoder;
    private final String ficticio;
    private final Semaphore turnos = new Semaphore(Runtime.getRuntime().availableProcessors());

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

    private <T> T porTurnos(Supplier<T> calculo) {
        turnos.acquireUninterruptibly();
        try {
            return calculo.get();
        } finally {
            turnos.release();
        }
    }
}
