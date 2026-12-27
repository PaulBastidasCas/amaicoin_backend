package ec.amaicoin.db.actor;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Declara al actor de una transacción que se abrió sin él. Solo hace falta al ingresar y al renovar la sesión: quién es
 * el usuario se sabe después de preguntarle a la base. En el resto lo hace {@link ActorAwareJpaTransactionManager}.
 */
@Component
public class TransactionActor {

    private final JdbcTemplate jdbc;

    public TransactionActor(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void declare(UUID userId) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("El actor se declara dentro de una transacción");
        }
        jdbc.queryForObject("SELECT set_config('app.user_id', ?, true)", String.class, userId.toString());
    }
}
