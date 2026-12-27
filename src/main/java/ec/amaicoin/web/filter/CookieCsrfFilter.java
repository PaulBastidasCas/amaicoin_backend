package ec.amaicoin.web.filter;

import ec.amaicoin.web.error.ApiException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Las dos rutas que usan la cookie de sesión exigen la cabecera {@value #HEADER}, con cualquier valor. Otra página no
 * puede agregarla: el navegador pregunta antes a la API, que solo acepta el origen de la PWA.
 */
public class CookieCsrfFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-AmaiCoin-Client";

    private final RequestMatcher rutasConCookie;
    private final HandlerExceptionResolver errores;

    public CookieCsrfFilter(HandlerExceptionResolver errores) {
        PathPatternRequestMatcher.Builder rutas = PathPatternRequestMatcher.withDefaults();
        this.rutasConCookie = new OrRequestMatcher(rutas.matcher("/api/auth/refresh"), rutas.matcher("/api/auth/logout"));
        this.errores = errores;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (rutasConCookie.matches(request) && request.getHeader(HEADER) == null) {
            errores.resolveException(request, response, null, new ApiException(HttpStatus.FORBIDDEN,
                    "MISSING_CLIENT_HEADER", "Falta la cabecera " + HEADER));
            return;
        }
        chain.doFilter(request, response);
    }
}
