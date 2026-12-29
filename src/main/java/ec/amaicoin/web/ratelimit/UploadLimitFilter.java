package ec.amaicoin.web.ratelimit;

import ec.amaicoin.config.RateLimitProperties;
import ec.amaicoin.web.error.ApiException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Cuántos archivos se reciben a la vez (RNF-SEG-25). Una captura ocupa memoria dos veces mientras se atiende: en el archivo
 * temporal, que en producción vive en la memoria, y al leerla para subirla. Sin un tope, unas cien a la vez apagarían el
 * servidor. Quien no encuentra lugar espera un poco sin que se lea su archivo y, si sigue lleno, recibe un 503.
 *
 * <p>La mitad de los lugares es solo para quien ingresó: así, nadie sin cuenta deja a los estudiantes sin poder pagar.
 */
public class UploadLimitFilter extends OncePerRequestFilter {

    private static final Duration ESPERA = Duration.ofSeconds(5);

    private final Semaphore conCuenta;
    private final Semaphore sinCuenta;
    private final Duration espera;
    private final HandlerExceptionResolver errores;

    public UploadLimitFilter(RateLimitProperties limites, HandlerExceptionResolver errores) {
        this(limites, errores, ESPERA);
    }

    /** @param espera cuánto aguarda quien no encuentra lugar */
    public UploadLimitFilter(RateLimitProperties limites, HandlerExceptionResolver errores, Duration espera) {
        int lugares = limites.simultaneousUploads();
        if (lugares < 2) {
            throw new IllegalArgumentException("RATE_LIMIT_UPLOADS debe ser 2 o más");
        }
        this.sinCuenta = new Semaphore(lugares / 2, true);
        this.conCuenta = new Semaphore(lugares - lugares / 2, true);
        this.errores = errores;
        this.espera = espera;
    }

    /** Solo los formularios con archivo: el resto de peticiones pesa poco. */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !StringUtils.startsWithIgnoreCase(request.getContentType(), "multipart/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Semaphore lugares = SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken
                ? conCuenta : sinCuenta;
        if (!consigueLugar(lugares)) {
            errores.resolveException(request, response, null,
                    ApiException.busy("Hay muchas capturas enviándose a la vez: inténtalo en unos segundos", ESPERA));
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            lugares.release();
        }
    }

    private boolean consigueLugar(Semaphore lugares) {
        try {
            return lugares.tryAcquire(espera.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
