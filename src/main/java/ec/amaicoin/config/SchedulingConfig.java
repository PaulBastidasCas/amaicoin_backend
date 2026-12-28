package ec.amaicoin.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Enciende las tareas programadas. Con varias instancias del backend, solo una debe tenerlas encendidas. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnBooleanProperty("amaicoin.scheduler.enabled")
public class SchedulingConfig {
}
