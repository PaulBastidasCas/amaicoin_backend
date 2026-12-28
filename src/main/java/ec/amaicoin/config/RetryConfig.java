package ec.amaicoin.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.resilience.annotation.EnableResilientMethods;

/** Enciende {@link ec.amaicoin.db.error.DbRetry}. Cada intento abre su propia transacción. */
@Configuration(proxyBeanMethods = false)
@EnableResilientMethods
public class RetryConfig {
}
