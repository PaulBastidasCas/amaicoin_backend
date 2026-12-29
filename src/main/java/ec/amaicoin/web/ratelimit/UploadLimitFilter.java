package ec.amaicoin.web.ratelimit;

import ec.amaicoin.config.RateLimitProperties;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.CurrentSession;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Cuántos archivos se reciben a la vez (RNF-SEG-25). Una captura ocupa memoria dos veces mientras se atiende: en el archivo
 * temporal, que en producción vive en la memoria, y al leerla para subirla. Sin un tope, unas cien a la vez apagarían el
 * servidor. Quien no encuentra lugar espera un poco sin que se lea su archivo y, si sigue lleno, recibe un 503.
 *
 * <p>La mitad de los lugares es solo para quien ingresó: así, nadie sin cuenta deja a los estudiantes sin poder pagar. Tampoco
 * los llena uno solo: cada cuenta ocupa dos como mucho, y cada red de quienes no ingresaron, la mitad de los suyos. Todo se
 * decide antes de leer el archivo, también cuántas capturas envió esa cuenta en la última hora.
 */
public class UploadLimitFilter extends OncePerRequestFilter {

    private static final Duration ESPERA = Duration.ofSeconds(5);
    private static final int POR_CUENTA = 2;                     // la que envía y la que reintenta
    private static final RequestMatcher CAPTURAS = RateLimitFilter.rutas("/api/student/orders/*/receipt");
    private static final RequestMatcher CON_ARCHIVO = RateLimitFilter.rutas("/api/student/orders/*/receipt",
            "/api/guest/orders/receipt", "/api/admin/products/images", "/api/admin/documents");

    private final Semaphore conCuenta;
    private final Semaphore sinCuenta;
    private final int porRed;
    private final Map<String, Integer> enCurso = new ConcurrentHashMap<>();
    private final UserRateLimiter porCuenta;
    private final Duration espera;
    private final HandlerExceptionResolver errores;

    public UploadLimitFilter(RateLimitProperties limites, UserRateLimiter porCuenta, HandlerExceptionResolver errores) {
        this(limites, porCuenta, errores, ESPERA);
    }

    /** @param espera cuánto aguarda quien no encuentra lugar */
    public UploadLimitFilter(RateLimitProperties limites, UserRateLimiter porCuenta, HandlerExceptionResolver errores,
            Duration espera) {
        int lugares = limites.simultaneousUploads();
        if (lugares < 2) {
            throw new IllegalArgumentException("RATE_LIMIT_UPLOADS debe ser 2 o más");
        }
        this.sinCuenta = new Semaphore(lugares / 2, true);
        this.conCuenta = new Semaphore(lugares - lugares / 2, true);
        this.porRed = Math.max(1, lugares / 4);
        this.porCuenta = porCuenta;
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
        CurrentSession sesion = SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken jwt
                ? CurrentSession.of(jwt) : null;
        String quien = sesion != null ? sesion.userId().toString() : RateLimitFilter.origen(request.getRemoteAddr());
        Semaphore lugares = sesion != null ? conCuenta : sinCuenta;
        boolean apuntado = false;
        boolean conLugar = false;
        try {
            if (!CON_ARCHIVO.matches(request)) {                 // Spring lo leería entero antes de responder lo mismo
                throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, HttpStatus.UNSUPPORTED_MEDIA_TYPE.name(),
                        "Aquí no se envían archivos");
            }
            apuntado = apuntar(quien, sesion != null ? POR_CUENTA : porRed);
            if (!apuntado) {
                throw lleno("Ya se están enviando otras capturas tuyas: espera a que terminen");
            }
            if (sesion != null && CAPTURAS.matches(request)) {
                porCuenta.check(sesion.userId(), UserRateLimiter.Use.SEND_RECEIPT);
            }
            conLugar = consigueLugar(lugares);
            if (!conLugar) {
                throw lleno("Hay muchas capturas enviándose a la vez: inténtalo en unos segundos");
            }
        } catch (ApiException rechazo) {
            if (apuntado) {
                borrar(quien);
            }
            errores.resolveException(request, response, null, rechazo);
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            lugares.release();
            borrar(quien);
        }
    }

    /** Falso, sin esperar, si ya tiene en camino todas las que puede. */
    private boolean apuntar(String quien, int maximo) {
        boolean[] cabe = new boolean[1];
        enCurso.compute(quien, (clave, cuantas) -> {
            int tiene = cuantas == null ? 0 : cuantas;
            cabe[0] = tiene < maximo;
            return cabe[0] ? tiene + 1 : cuantas;
        });
        return cabe[0];
    }

    private void borrar(String quien) {
        enCurso.computeIfPresent(quien, (clave, cuantas) -> cuantas == 1 ? null : cuantas - 1);
    }

    private boolean consigueLugar(Semaphore lugares) {
        try {
            return lugares.tryAcquire(espera.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static ApiException lleno(String mensaje) {
        return ApiException.busy(mensaje, ESPERA);
    }
}
