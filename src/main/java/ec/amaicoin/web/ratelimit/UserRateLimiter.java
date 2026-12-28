package ec.amaicoin.web.ratelimit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import ec.amaicoin.config.RateLimitProperties;
import ec.amaicoin.web.error.ApiException;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import java.time.Duration;
import java.util.UUID;
import java.util.function.ToIntFunction;
import org.springframework.stereotype.Component;

/** Cuántas veces puede hacer algo cada cuenta, desde cualquier dispositivo. Cuenta en la memoria de esta instancia. */
@Component
public class UserRateLimiter {

    /** Lo que se cuenta por separado. */
    public enum Use {

        /** Cualquier llamada: la base tiene pocas conexiones y las comparte toda la escuela. */
        REQUEST(Duration.ofMinutes(1), RateLimitProperties::requestsPerMinute,
                "Demasiadas peticiones seguidas: espera un momento"),

        /** Canjear un código (RF-GAM-04.6): así no los adivina. */
        REDEEM_CODE(Duration.ofHours(1), RateLimitProperties::codesPerHour,
                "Probaste muchos códigos seguidos: espera unos minutos"),

        /** Enviar una captura (RNF-SEG-08): se guarda antes de crear el pedido, aunque la base lo rechace. */
        SEND_RECEIPT(Duration.ofHours(1), RateLimitProperties::receiptsPerHour,
                "Enviaste muchas capturas seguidas: espera unos minutos");

        private final Duration plazo;
        private final ToIntFunction<RateLimitProperties> veces;
        private final String mensaje;

        Use(Duration plazo, ToIntFunction<RateLimitProperties> veces, String mensaje) {
            this.plazo = plazo;
            this.veces = veces;
            this.mensaje = mensaje;
        }
    }

    private static final int MAX_CUENTAS = 50_000;

    private record Clave(Use uso, UUID userId) {
    }

    private final RateLimitProperties limites;
    private final Cache<Clave, Bucket> cubos =
            Caffeine.newBuilder().maximumSize(MAX_CUENTAS).expireAfterAccess(Duration.ofHours(1)).build();

    public UserRateLimiter(RateLimitProperties limites) {
        this.limites = limites;
    }

    /** Cuenta una vez más. Pasado el límite, responde 429. */
    public void check(UUID userId, Use uso) {
        ConsumptionProbe consumo = cubos.get(new Clave(uso, userId), clave -> nuevoCubo(uso))
                .tryConsumeAndReturnRemaining(1);
        if (!consumo.isConsumed()) {
            throw ApiException.tooManyRequests(uso.mensaje, Duration.ofNanos(consumo.getNanosToWaitForRefill()));
        }
    }

    private Bucket nuevoCubo(Use uso) {
        int veces = uso.veces.applyAsInt(limites);
        return Bucket.builder().addLimit(limite -> limite.capacity(veces).refillGreedy(veces, uso.plazo)).build();
    }
}
