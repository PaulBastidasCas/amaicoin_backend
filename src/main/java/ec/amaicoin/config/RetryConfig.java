package ec.amaicoin.config;

import ec.amaicoin.db.error.RetryingTransactionTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.resilience.annotation.EnableResilientMethods;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Enciende {@link ec.amaicoin.db.error.DbRetry}. Cada intento abre su propia transacción. */
@Configuration(proxyBeanMethods = false)
@EnableResilientMethods
public class RetryConfig {

    /** Reemplaza al de Spring Boot: el mismo, pero repite lo que choca. */
    @Bean
    TransactionTemplate transactionTemplate(PlatformTransactionManager transacciones) {
        return new RetryingTransactionTemplate(transacciones);
    }
}
