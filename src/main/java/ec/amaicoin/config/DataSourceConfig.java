package ec.amaicoin.config;

import com.zaxxer.hikari.HikariDataSource;
import ec.amaicoin.db.actor.ActorAwareJpaTransactionManager;
import ec.amaicoin.db.actor.ActorProvider;
import ec.amaicoin.db.channel.ChannelRoutingDataSource;
import jakarta.persistence.EntityManagerFactory;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Las dos conexiones con la base y el gestor de transacciones que declara al actor. Flyway usa la suya, aparte. */
@Configuration(proxyBeanMethods = false)
public class DataSourceConfig {

    /** Por una conexión libre. Con los 30 s de fábrica, las peticiones se acumularían en la hora pico. */
    private static final Duration ESPERA = Duration.ofSeconds(10);

    @Bean
    ChannelRoutingDataSource dataSource(
            @Value("${spring.datasource.url}") String url,
            @Value("${spring.datasource.username}") String usuario,
            @Value("${spring.datasource.password}") String clave,
            @Value("${spring.datasource.hikari.maximum-pool-size}") int conexiones,
            @Value("${amaicoin.datasource.admin.url}") String urlAdmin,
            @Value("${amaicoin.datasource.admin.username}") String usuarioAdmin,
            @Value("${amaicoin.datasource.admin.password}") String claveAdmin,
            @Value("${amaicoin.datasource.admin.maximum-pool-size}") int conexionesAdmin) {
        return new ChannelRoutingDataSource(
                grupo("comun", url, usuario, clave, conexiones),
                grupo("administracion", urlAdmin, usuarioAdmin, claveAdmin, conexionesAdmin));
    }

    @Bean
    ActorAwareJpaTransactionManager transactionManager(EntityManagerFactory entityManagerFactory, ActorProvider actores) {
        return new ActorAwareJpaTransactionManager(entityManagerFactory, actores);
    }

    private static HikariDataSource grupo(String nombre, String url, String usuario, String clave, int conexiones) {
        HikariDataSource grupo = new HikariDataSource();
        grupo.setPoolName(nombre);
        grupo.setJdbcUrl(url);
        grupo.setUsername(usuario);
        grupo.setPassword(clave);
        grupo.setMaximumPoolSize(conexiones);
        grupo.setConnectionTimeout(ESPERA.toMillis());
        // Ninguna consulta dura más de 5 s (RNF-REN-03): si en 20 no llegó nada, la red se cortó. Sin esto, esa petición y su conexión
        // esperarían varios minutos.
        grupo.addDataSourceProperty("socketTimeout", "20");
        grupo.addDataSourceProperty("tcpKeepAlive", "true");
        return grupo;
    }
}
