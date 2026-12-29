package ec.amaicoin.db.error;

import java.util.concurrent.ThreadLocalRandom;
import org.jspecify.annotations.Nullable;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Lo mismo que {@link DbRetry}, para los métodos que además hacen algo fuera de la base: comparar una contraseña,
 * preguntarle a Google o abrir dos transacciones. Repite solo la transacción que chocó, no el método entero.
 */
public class RetryingTransactionTemplate extends TransactionTemplate {

    private static final int REINTENTOS = 3;
    private static final long PRIMERA_ESPERA = 50;               // milisegundos; se duplica en cada intento
    private static final long VARIACION = 25;

    public RetryingTransactionTemplate(PlatformTransactionManager transacciones) {
        super(transacciones);
    }

    @Override
    public <T extends @Nullable Object> T execute(TransactionCallback<T> accion) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            return super.execute(accion);                        // es parte de otra: la repite quien la abrió
        }
        for (int intento = 0; ; intento++) {
            try {
                return super.execute(accion);
            } catch (RuntimeException ex) {
                if (intento == REINTENTOS || !DbErrorCode.isConflict(ex)) {
                    throw ex;
                }
                esperar(intento, ex);
            }
        }
    }

    private static void esperar(int intento, RuntimeException choque) {
        try {
            Thread.sleep((PRIMERA_ESPERA << intento) + ThreadLocalRandom.current().nextLong(VARIACION));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw choque;
        }
    }
}
