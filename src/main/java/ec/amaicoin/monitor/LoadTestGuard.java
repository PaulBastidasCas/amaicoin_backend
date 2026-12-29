package ec.amaicoin.monitor;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * El perfil {@code carga} guarda las capturas en la memoria y no envía correos: con la base de verdad, un pago se quedaría sin su
 * comprobante. Por eso solo arranca con una que haya preparado carga/preparar.py.
 */
@Component
@Profile("carga")
public class LoadTestGuard {

    public LoadTestGuard(JdbcTemplate jdbc) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.carga_topes') IS NOT NULL", Boolean.class))) {
            throw new IllegalStateException("El perfil «carga» es solo para medir: esta base no la preparó carga/preparar.py."
                    + " Quita «carga» de SPRING_PROFILES_ACTIVE");
        }
    }
}
