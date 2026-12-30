package ec.amaicoin.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.amaicoin.security.auth.infrastructure.PasswordHasher;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

/** RNF-REN-07: con un núcleo, calcular un hash en el hilo virtual de la petición detenía a todas las demás. */
class PasswordHasherTest {

    private final AtomicReference<Thread> calculo = new AtomicReference<>();
    private final PasswordHasher hashes = new PasswordHasher(new PasswordEncoder() {
        @Override
        public String encode(CharSequence clave) {
            calculo.set(Thread.currentThread());
            if ("falla".contentEquals(clave)) {
                throw new IllegalArgumentException("clave inválida");
            }
            return "h:" + clave;
        }

        @Override
        public boolean matches(CharSequence clave, String hash) {
            calculo.set(Thread.currentThread());
            return ("h:" + clave).equals(hash);
        }
    });

    @Test
    void calculaFueraDelHiloDeLaPeticion() throws Exception {
        AtomicReference<String> hash = new AtomicReference<>();
        Thread peticion = Thread.startVirtualThread(() -> hash.set(hashes.hash("secreta")));
        peticion.join();
        assertThat(hash.get()).isEqualTo("h:secreta");
        assertThat(calculo.get().isVirtual()).isFalse();
        assertThat(calculo.get().isDaemon()).isTrue();
    }

    @Test
    void comparaIgualQueAntes() {
        assertThat(hashes.matches("secreta", "h:secreta")).isTrue();
        assertThat(hashes.matches("otra", "h:secreta")).isFalse();
        calculo.set(null);
        assertThat(hashes.matches("secreta", null)).isFalse();
        assertThat(calculo.get()).as("sin cuenta también calcula: el tiempo no la delata").isNotNull();
        assertThat(hashes.hash("cafe\u0301")).isEqualTo("h:caf\u00e9");
    }

    @Test
    void elErrorLlegaComoEs() {
        assertThatThrownBy(() -> hashes.hash("falla")).isInstanceOf(IllegalArgumentException.class).hasMessage("clave inválida");
    }
}
