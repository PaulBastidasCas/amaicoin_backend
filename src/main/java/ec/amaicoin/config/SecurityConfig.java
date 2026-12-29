package ec.amaicoin.config;

import ec.amaicoin.domain.enums.UserRole;
import ec.amaicoin.monitor.RequestMeter;
import ec.amaicoin.monitor.RequestMeterFilter;
import ec.amaicoin.web.error.SecurityProblemHandler;
import ec.amaicoin.web.filter.ChannelFilter;
import ec.amaicoin.web.filter.CookieCsrfFilter;
import ec.amaicoin.web.ratelimit.RateLimitFilter;
import ec.amaicoin.web.ratelimit.UploadLimitFilter;
import ec.amaicoin.web.ratelimit.UserRateLimitFilter;
import ec.amaicoin.web.ratelimit.UserRateLimiter;
import jakarta.servlet.DispatcherType;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/** Quién puede llamar a cada grupo de rutas (SAD 6.2), desde qué origen y con qué cabeceras se responde. */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

    private static final String[] SIN_JWT = {"/api/public/**", "/api/auth/**", "/api/guest/**"};

    @Bean
    SecurityFilterChain api(HttpSecurity http, WebProperties web, RateLimitProperties limites,
            UserRateLimiter porCuenta, RequestMeter medidor,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver errores) throws Exception {
        SecurityProblemHandler rechazo = new SecurityProblemHandler(errores);
        return http
                .cors(cors -> cors.configurationSource(origenes(web)))
                // El JWT viaja en una cabecera que el navegador no agrega solo; la cookie la protege CookieCsrfFilter.
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sesion -> sesion.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .headers(cabeceras -> cabeceras
                        .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'"))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER)))
                .authorizeHttpRequests(rutas -> rutas
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(SIN_JWT).permitAll()
                        .requestMatchers("/actuator/health/**").permitAll()
                        .requestMatchers("/api/account/**").authenticated()
                        .requestMatchers("/api/student/**").hasRole(UserRole.STUDENT.name())
                        .requestMatchers("/api/vendor/**").hasAnyRole(UserRole.VENDOR.name(), UserRole.ADMIN.name())
                        .requestMatchers("/api/admin/**").hasRole(UserRole.ADMIN.name())
                        .anyRequest().denyAll())
                .oauth2ResourceServer(servidor -> servidor
                        .bearerTokenResolver(jwtDeLaCabecera())
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(SecurityConfig::sesion))
                        .authenticationEntryPoint(rechazo)
                        .accessDeniedHandler(rechazo))
                .exceptionHandling(excepciones -> excepciones
                        .authenticationEntryPoint(rechazo)
                        .accessDeniedHandler(rechazo))
                .addFilterBefore(new RequestMeterFilter(medidor), CorsFilter.class)
                .addFilterAfter(new RateLimitFilter(limites, errores), CorsFilter.class)
                .addFilterAfter(new CookieCsrfFilter(errores), CorsFilter.class)
                .addFilterAfter(new UserRateLimitFilter(porCuenta, errores), AuthorizationFilter.class)
                .addFilterAfter(new UploadLimitFilter(limites, porCuenta, errores), AuthorizationFilter.class)
                .addFilterAfter(new ChannelFilter(), AuthorizationFilter.class)
                .build();
    }

    /** Donde no hace falta el JWT, uno vencido no estorba: la PWA lo sigue enviando cuando pide renovarlo. */
    private static BearerTokenResolver jwtDeLaCabecera() {
        BearerTokenResolver cabecera = new DefaultBearerTokenResolver();
        PathPatternRequestMatcher.Builder rutas = PathPatternRequestMatcher.withDefaults();
        RequestMatcher sinJwt = new OrRequestMatcher(
                List.of(SIN_JWT).stream().<RequestMatcher>map(rutas::matcher).toList());
        return peticion -> sinJwt.matches(peticion) ? null : cabecera.resolve(peticion);
    }

    /** El nombre de la sesión es el id del usuario: es lo que ActorProvider declara en la base. */
    private static JwtAuthenticationToken sesion(Jwt jwt) {
        return new JwtAuthenticationToken(jwt,
                AuthorityUtils.createAuthorityList("ROLE_" + jwt.getClaimAsString(JwtConfig.ROLE)));
    }

    private static UrlBasedCorsConfigurationSource origenes(WebProperties web) {
        CorsConfiguration pwa = new CorsConfiguration();
        pwa.setAllowedOrigins(web.allowedOrigins());
        pwa.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE"));
        pwa.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE, CookieCsrfFilter.HEADER));
        pwa.setExposedHeaders(List.of(HttpHeaders.RETRY_AFTER));
        pwa.setAllowCredentials(true);
        pwa.setMaxAge(Duration.ofHours(1));
        UrlBasedCorsConfigurationSource todas = new UrlBasedCorsConfigurationSource();
        todas.registerCorsConfiguration("/**", pwa);
        return todas;
    }
}
