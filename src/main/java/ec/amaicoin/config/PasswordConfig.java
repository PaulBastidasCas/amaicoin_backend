package ec.amaicoin.config;

import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Argon2id con lo que recomienda OWASP: 19 MiB, 2 pasadas y un hilo. Cada hash lleva el prefijo {@code {argon2}}, que la
 * base exige; así se podrá cambiar de algoritmo sin invalidar los hashes guardados.
 */
@Configuration(proxyBeanMethods = false)
public class PasswordConfig {

    private static final String ALGORITMO = "argon2";

    @Bean
    PasswordEncoder passwordEncoder() {
        return new DelegatingPasswordEncoder(ALGORITMO, Map.of(ALGORITMO, new Argon2PasswordEncoder(16, 32, 1, 19_456, 2)));
    }
}
