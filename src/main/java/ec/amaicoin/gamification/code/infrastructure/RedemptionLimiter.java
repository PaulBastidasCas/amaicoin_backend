package ec.amaicoin.gamification.code.infrastructure;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import ec.amaicoin.config.RateLimitProperties;
import ec.amaicoin.web.error.ApiException;
import io.github.bucket4j.Bucket;
import java.time.Duration;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Cuántos códigos puede probar un estudiante por hora (RF-GAM-04.6), para que no los adivine. */
@Component
public class RedemptionLimiter {

    private static final Duration PLAZO = Duration.ofHours(1);
    private static final int MAX_USUARIOS = 50_000;

    private final int intentos;
    private final Cache<UUID, Bucket> cubos =
            Caffeine.newBuilder().maximumSize(MAX_USUARIOS).expireAfterAccess(PLAZO).build();

    public RedemptionLimiter(RateLimitProperties limites) {
        this.intentos = limites.codesPerHour();
    }

    public void check(UUID userId) {
        Bucket cubo = cubos.get(userId, id -> Bucket.builder()
                .addLimit(limite -> limite.capacity(intentos).refillGreedy(intentos, PLAZO)).build());
        if (!cubo.tryConsume(1)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS",
                    "Probaste muchos códigos seguidos: espera unos minutos");
        }
    }
}
