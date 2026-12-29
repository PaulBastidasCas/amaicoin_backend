package ec.amaicoin.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.amaicoin.config.JwtConfig;
import ec.amaicoin.config.RateLimitProperties;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.ratelimit.UserRateLimitFilter;
import ec.amaicoin.web.ratelimit.UserRateLimiter;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.servlet.ModelAndView;

/** RNF-SEG-08: una cuenta no puede acaparar la base ni llenar el almacenamiento, aunque cambie de red. */
class UserRateLimitFilterTest {

    private final UserRateLimiter limite = new UserRateLimiter(new RateLimitProperties(1, 1, 1, 1, 3, 1, 2, 2));
    private final UserRateLimitFilter filtro = new UserRateLimitFilter(limite,
            (peticion, respuesta, controlador, error) -> {
                respuesta.setStatus(((ApiException) error).getStatus().value());
                return new ModelAndView();
            });

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void cadaCuentaTieneSuPropioLimite() throws Exception {
        UUID ana = UUID.randomUUID();
        for (int i = 0; i < 3; i++) {
            assertThat(llamar(ana)).isEqualTo(200);
        }
        assertThat(llamar(ana)).isEqualTo(429);
        assertThat(llamar(UUID.randomUUID())).isEqualTo(200);
    }

    @Test
    void sinSesionNoCuenta() throws Exception {
        for (int i = 0; i < 10; i++) {
            assertThat(llamar(null)).isEqualTo(200);
        }
    }

    @Test
    void lasCapturasYLosCodigosSeCuentanAparte() {
        UUID ana = UUID.randomUUID();
        limite.check(ana, UserRateLimiter.Use.REDEEM_CODE);
        limite.check(ana, UserRateLimiter.Use.SEND_RECEIPT);
        limite.check(ana, UserRateLimiter.Use.SEND_RECEIPT);
        assertThatThrownBy(() -> limite.check(ana, UserRateLimiter.Use.SEND_RECEIPT))
                .isInstanceOfSatisfying(ApiException.class, rechazo -> assertThat(rechazo.getRetryAfter())
                        .isBetween(Duration.ofMinutes(29), Duration.ofMinutes(30)));
    }

    private int llamar(UUID usuario) throws Exception {
        SecurityContextHolder.clearContext();
        if (usuario != null) {
            SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(Jwt.withTokenValue("x")
                    .header("alg", "none").subject(usuario.toString())
                    .claim(JwtConfig.SESSION, UUID.randomUUID().toString()).build()));
        }
        MockHttpServletResponse respuesta = new MockHttpServletResponse();
        filtro.doFilter(new MockHttpServletRequest("GET", "/api/student/orders"), respuesta, new MockFilterChain());
        return respuesta.getStatus();
    }
}
