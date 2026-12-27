package ec.amaicoin.db.channel;

import java.util.function.Supplier;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Las dos conexiones del backend con la base (SAD 6.2). El rol ADMIN solo vale por el canal de administración, y lo
 * comprueba la propia base. Si nadie elige, se usa el común.
 *
 * <pre>{@code
 * try (var canal = DbChannel.ADMIN.open()) {
 *     servicio.hacerAlgo();   // las transacciones que se abran aquí van por el canal de administración
 * }
 * }</pre>
 */
public enum DbChannel {

    /** Estudiantes, invitados y vendedores: usuario {@code amaicoin_backend}. */
    COMMON,

    /** Ingreso, cuentas, panel del administrador y tareas programadas: usuario {@code amaicoin_backend_admin}. */
    ADMIN;

    private static final ThreadLocal<DbChannel> CURRENT = new ThreadLocal<>();

    public static DbChannel current() {
        DbChannel elegido = CURRENT.get();
        return elegido != null ? elegido : COMMON;
    }

    /**
     * Elige este canal hasta que se cierre lo que devuelve; entonces vuelve el anterior.
     *
     * @throws IllegalStateException si ya hay una transacción abierta por otro canal: su conexión ya se tomó y el
     *         cambio no tendría efecto
     */
    public Scope open() {
        if (current() != this && TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException(
                    "Ya hay una transacción abierta por el canal " + current() + ": elige " + this + " antes de abrirla");
        }
        DbChannel anterior = CURRENT.get();
        CURRENT.set(this);
        return () -> {
            if (anterior == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(anterior);
            }
        };
    }

    /** Ejecuta la acción por este canal y devuelve su resultado. */
    public <T> T call(Supplier<T> accion) {
        try (Scope canal = open()) {
            return accion.get();
        }
    }

    /** Un tramo de código que usa un canal. Se cierra en el mismo hilo que lo abrió. */
    @FunctionalInterface
    public interface Scope extends AutoCloseable {

        @Override
        void close();
    }
}
