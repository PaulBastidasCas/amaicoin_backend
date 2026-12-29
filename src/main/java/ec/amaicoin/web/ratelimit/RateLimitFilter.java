package ec.amaicoin.web.ratelimit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import ec.amaicoin.config.RateLimitProperties;
import ec.amaicoin.web.error.ApiException;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Frena las ráfagas en las rutas que no piden JWT, por IP. Cuenta en la memoria de esta instancia: el límite exacto de
 * contraseñas por cuenta lo lleva la base.
 */
public class RateLimitFilter extends OncePerRequestFilter {

    private static final int MAX_ORIGENES = 100_000;
    private static final Pattern IPV6 = Pattern.compile("[0-9a-fA-F:.]*:[0-9a-fA-F:.]*");
    private static final int RED_IPV6 = 8;                       // 64 bits: lo que recibe una casa o un teléfono
    private static final int CAPTURAS_POR_PEDIDO = 3;            // la primera, y un par por si la señal falla

    private record Regla(String nombre, int veces, Duration plazo, RequestMatcher rutas) {

        Bucket nuevoCubo() {
            return Bucket.builder().addLimit(limite -> limite.capacity(veces).refillGreedy(veces, plazo)).build();
        }
    }

    private record Clave(String regla, String origen) {
    }

    private final List<Regla> reglas;
    private final HandlerExceptionResolver errores;
    private final Cache<Clave, Bucket> cubos =
            Caffeine.newBuilder().maximumSize(MAX_ORIGENES).expireAfterAccess(Duration.ofHours(1)).build();

    public RateLimitFilter(RateLimitProperties limites, HandlerExceptionResolver errores) {
        this.errores = errores;
        this.reglas = List.of(                                   // vale la primera que coincide
                new Regla("enlaces", limites.linksPerHour(), Duration.ofHours(1),
                        rutas("/api/auth/register", "/api/auth/links")),
                new Regla("ingresos", limites.loginsPerMinute(), Duration.ofMinutes(1),
                        rutas("/api/auth/login", "/api/auth/verify-email", "/api/auth/reset-password", "/api/auth/unlock",
                                "/api/auth/reset-pin")),
                new Regla("pedidos de invitado", limites.guestOrdersPerHour(), Duration.ofHours(1),
                        PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/guest/orders")),
                new Regla("capturas de invitado", limites.guestOrdersPerHour() * CAPTURAS_POR_PEDIDO, Duration.ofHours(1),
                        rutas("/api/guest/orders/receipt")),
                // También entrar con Google: no hay contraseña que adivinar, y un curso entero ingresa a la vez por la misma IP.
                // Y la comprobación de salud, que cualquiera puede llamar y consulta la base.
                new Regla("resto", limites.publicRequestsPerMinute(), Duration.ofMinutes(1),
                        rutas("/api/auth/**", "/api/public/**", "/api/guest/**", "/actuator/health/**")));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        for (Regla regla : reglas) {
            if (regla.rutas().matches(request)) {
                Clave clave = new Clave(regla.nombre(), origen(request.getRemoteAddr()));
                ConsumptionProbe consumo = cubos.get(clave, c -> regla.nuevoCubo()).tryConsumeAndReturnRemaining(1);
                if (!consumo.isConsumed()) {
                    rechazar(request, response, Duration.ofNanos(consumo.getNanosToWaitForRefill()));
                    return;
                }
                break;
            }
        }
        chain.doFilter(request, response);
    }

    private void rechazar(HttpServletRequest request, HttpServletResponse response, Duration espera) {
        errores.resolveException(request, response, null,
                ApiException.tooManyRequests("Demasiados intentos seguidos: espera un momento", espera));
    }

    /** En IPv6 cada equipo tiene millones de direcciones, así que se cuenta su red. */
    static String origen(String ip) {
        String direccion = ip.indexOf('%') < 0 ? ip : ip.substring(0, ip.indexOf('%'));
        if (!IPV6.matcher(direccion).matches()) {
            return direccion;
        }
        try {
            byte[] bytes = InetAddress.getByName(direccion).getAddress();
            return bytes.length > RED_IPV6 ? HexFormat.of().formatHex(Arrays.copyOf(bytes, RED_IPV6)) : direccion;
        } catch (UnknownHostException ex) {
            return direccion;
        }
    }

    static RequestMatcher rutas(String... patrones) {
        PathPatternRequestMatcher.Builder ruta = PathPatternRequestMatcher.withDefaults();
        return new OrRequestMatcher(Arrays.stream(patrones).<RequestMatcher>map(ruta::matcher).toList());
    }
}
