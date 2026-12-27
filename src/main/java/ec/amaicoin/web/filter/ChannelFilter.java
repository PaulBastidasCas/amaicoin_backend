package ec.amaicoin.web.filter;

import ec.amaicoin.db.channel.DbChannel;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Elige el canal de la base para toda la petición (SAD 6.2): el de administración para el ingreso, las cuentas, el panel
 * y todo lo que haga un administrador; el común para el resto. Va después de autorizar.
 */
public class ChannelFilter extends OncePerRequestFilter {

    private final RequestMatcher rutasDeAdministracion;

    public ChannelFilter() {
        PathPatternRequestMatcher.Builder rutas = PathPatternRequestMatcher.withDefaults();
        this.rutasDeAdministracion = new OrRequestMatcher(rutas.matcher("/api/auth/**"),
                rutas.matcher("/api/account/**"), rutas.matcher("/api/admin/**"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        DbChannel canal = rutasDeAdministracion.matches(request) || esAdministrador() ? DbChannel.ADMIN : DbChannel.COMMON;
        try (DbChannel.Scope abierto = canal.open()) {
            chain.doFilter(request, response);
        }
    }

    private static boolean esAdministrador() {
        Authentication sesion = SecurityContextHolder.getContext().getAuthentication();
        return sesion != null
                && sesion.getAuthorities().stream().anyMatch(permiso -> "ROLE_ADMIN".equals(permiso.getAuthority()));
    }
}
