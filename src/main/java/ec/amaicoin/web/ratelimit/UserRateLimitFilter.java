package ec.amaicoin.web.ratelimit;

import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.CurrentSession;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/** Frena a la cuenta que llama sin parar en las rutas con JWT. Las demás las cuida {@link RateLimitFilter}, por IP. */
public class UserRateLimitFilter extends OncePerRequestFilter {

    private final UserRateLimiter limite;
    private final HandlerExceptionResolver errores;

    public UserRateLimitFilter(UserRateLimiter limite, HandlerExceptionResolver errores) {
        this.limite = limite;
        this.errores = errores;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken sesion) {
            try {
                limite.check(CurrentSession.of(sesion).userId(), UserRateLimiter.Use.REQUEST);
            } catch (ApiException rechazo) {
                errores.resolveException(request, response, null, rechazo);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
