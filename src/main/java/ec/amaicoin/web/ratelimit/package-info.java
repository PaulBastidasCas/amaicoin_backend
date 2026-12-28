/**
 * Límite de frecuencia por IP y por usuario.
 * <p>Clases: RateLimitFilter (por IP, en las rutas sin JWT), UserRateLimitFilter (por cuenta, en las demás) y
 * UserRateLimiter, que además cuenta los canjes y las capturas. Con Bucket4j y Caffeine.
 */
package ec.amaicoin.web.ratelimit;
