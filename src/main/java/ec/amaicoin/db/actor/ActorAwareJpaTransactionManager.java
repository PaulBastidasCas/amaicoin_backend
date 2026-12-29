package ec.amaicoin.db.actor;

import jakarta.persistence.EntityManagerFactory;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.datasource.ConnectionHolder;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Al abrir cada transacción declara en su conexión quién actúa y desde qué sesión ({@code app.user_id} y
 * {@code app.session_id}). Es lo que leen la RLS y las funciones de la base. Los valores son locales a la transacción: al
 * terminar desaparecen y no pasan a otro usuario del grupo de conexiones ni del pooler. Si no se pueden declarar, la
 * transacción no se abre.
 */
public class ActorAwareJpaTransactionManager extends JpaTransactionManager {

    private static final String DECLARAR_ACTOR = "SELECT set_config('app.user_id', ?, true),"
            + " set_config('app.session_id', ?, true)";

    private final transient ActorProvider actores;

    public ActorAwareJpaTransactionManager(EntityManagerFactory entityManagerFactory, ActorProvider actores) {
        super(entityManagerFactory);
        this.actores = actores;
    }

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {
        String actor = actores.current().map(UUID::toString).orElse("");   // antes de tomar una conexión
        String sesion = actores.session().map(UUID::toString).orElse("");
        super.doBegin(transaction, definition);
        try {
            declarar(actor, sesion);
        } catch (SQLException | RuntimeException ex) {
            deshacer(transaction, ex);
            throw new CannotCreateTransactionException("No se pudo declarar al actor de la transacción", ex);
        }
    }

    private void declarar(String actor, String sesion) throws SQLException {
        Object recurso = TransactionSynchronizationManager.getResource(
                Objects.requireNonNull(getDataSource(), "El gestor de transacciones no conoce el DataSource"));
        if (!(recurso instanceof ConnectionHolder conexion)) {
            throw new IllegalStateException("La transacción no expone su conexión JDBC");
        }
        try (PreparedStatement sentencia = conexion.getConnection().prepareStatement(DECLARAR_ACTOR)) {
            sentencia.setString(1, actor);
            sentencia.setString(2, sesion);
            sentencia.execute();
        }
    }

    /** Spring no limpia si falla doBegin: sin esto, la conexión quedaría tomada y ligada al hilo. */
    private void deshacer(Object transaction, Exception causa) {
        try {
            Object recurso = TransactionSynchronizationManager.getResource(obtainEntityManagerFactory());
            if (recurso instanceof EntityManagerHolder holder) {
                holder.getEntityManager().getTransaction().rollback();
            }
        } catch (RuntimeException ex) {
            causa.addSuppressed(ex);
        } finally {
            doCleanupAfterCompletion(transaction);
        }
    }
}
