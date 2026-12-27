package ec.amaicoin.web.error;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;

/** Los rechazos de Spring Security ocurren antes de los controladores: los pasa a {@link ApiExceptionHandler}. */
public class SecurityProblemHandler implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final HandlerExceptionResolver errores;

    public SecurityProblemHandler(HandlerExceptionResolver errores) {
        this.errores = errores;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException error) {
        errores.resolveException(request, response, null, error);
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException error) {
        errores.resolveException(request, response, null, error);
    }
}
