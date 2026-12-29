package ec.amaicoin.monitor;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

/** Mide cada petición a la API. Las que traen un archivo no: su tiempo es el de la señal del teléfono y el de Cloudinary. */
public class RequestMeterFilter extends OncePerRequestFilter {

    private final RequestMeter medidor;

    public RequestMeterFilter(RequestMeter medidor) {
        this.medidor = medidor;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/")
                || StringUtils.startsWithIgnoreCase(request.getContentType(), "multipart/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long inicio = System.nanoTime();
        int estado = 500;                                        // si se escapa una excepción, Tomcat responde eso
        try {
            chain.doFilter(request, response);
            estado = response.getStatus();
        } finally {
            medidor.record(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicio), estado);
        }
    }
}
