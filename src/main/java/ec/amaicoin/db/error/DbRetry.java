package ec.amaicoin.db.error;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.reflect.Method;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.resilience.retry.MethodRetryPredicate;

/**
 * Repite la transacción completa si chocó con otra: serialización, interbloqueo o espera de un bloqueo (RNF-REN-04). Va
 * en servicios cuyo método se puede repetir porque lo anterior se deshizo entero: solo tocan la base.
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Retryable(predicate = DbRetry.Conflict.class, maxRetries = 3, delay = 50, jitter = 25, multiplier = 2)
public @interface DbRetry {

    /** Una consulta que tardó demasiado no cuenta: repetirla solo cargaría más a la base. */
    class Conflict implements MethodRetryPredicate {

        @Override
        public boolean shouldRetry(Method method, Throwable error) {
            return DbErrorCode.isConflict(error);
        }
    }
}
